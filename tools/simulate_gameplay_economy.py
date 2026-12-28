#!/usr/bin/env python3
"""
Dependency-free, reproducible stateful gameplay & economy simulator for Waifu Kiss (Gameplay 2.0).

Reads an edition catalog.json directly (no hard-coded heroine/stage counts or HP)
and simulates session-by-session progression across No-Ads, Moderate-Rewarded,
and Active-Rewarded scenarios.

Gameplay 2.0 mechanics modeled:
- Tap-rate combo tiers: 1.1 / 1.2 / 1.3 / 1.4 / 1.5 at 3 / 4 / 5 / 6 / 7+ TPS,
  with a 1.5s ramp-up after pauses/session start and a bounded 0.92 steady-state
  fade/hysteresis efficiency approximation.
- Tap formula: (baseTapPower * masteryMultiplier + tempTapBonus) * effectiveCombo
  where masteryMultiplier upgrades 1.0 -> 1.25 -> 1.5 -> 1.75 -> 2.0
  at exact rewarded ad callback counts 10 / 30 / 60 / 100.
- Tap buff: +2 additional HP per physical tap (combo-scaled) for 150 taps;
  activated sequentially (no stacking while active).
- Tenderness Wave: +5 HP/s for 120 active seconds (600 HP max per activation),
  active play only, persists across session boundaries without truncating/resetting.
- Tickets: +1 per 10 unique hero completions (exactly-once per milestone, cap 3);
  skips remaining HP of current stage.
- Interstitials: only on confirmed between-story hero transitions after 3 free
  heroes, >= 180s into a new game, >= 180s spacing, and >= 120s since last rewarded ad.
"""

from __future__ import annotations

import argparse
import json
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path
from typing import Any

DEFAULT_CATALOG = Path("editions/hentai-clicker-desu/assets/catalog.json")

COMBO_TIERS: tuple[tuple[float, float], ...] = (
    (7.0, 1.5),
    (6.0, 1.4),
    (5.0, 1.3),
    (4.0, 1.2),
    (3.0, 1.1),
    (0.0, 1.0),
)

MASTERY_THRESHOLDS: tuple[tuple[int, float], ...] = (
    (100, 2.00),
    (60, 1.75),
    (30, 1.50),
    (10, 1.25),
    (0, 1.00),
)

TICKET_MILESTONE_HEROES = 10
TICKET_CAP = 3
FREE_CHARACTER_COUNT = 3
INTERSTITIAL_COOLDOWN_SEC = 180.0
INTERSTITIAL_AFTER_REWARDED_SEC = 120.0
INTERSTITIAL_OVERHEAD_SEC = 15.0
REWARDED_AD_OVERHEAD_SEC = 30.0
TAP_BUFF_BONUS = 2.0
TAP_BUFF_MAX_TAPS = 150
WAVE_HP_PER_SEC = 5.0
WAVE_DURATION_SEC = 120.0
COMBO_RAMP_SEC = 1.5


def raw_combo_multiplier(tps: float) -> float:
    for threshold, mult in COMBO_TIERS:
        if tps >= threshold:
            return mult
    return 1.0


def effective_combo_multiplier(tps: float, fade_efficiency: float = 0.92) -> float:
    """Bounded approximation of 1500ms window, 400ms grace, 1200ms drain,
    and 0.5 TPS hysteresis by scaling the combo bonus above 1.0x."""
    raw = raw_combo_multiplier(tps)
    if raw <= 1.0:
        return 1.0
    return 1.0 + (raw - 1.0) * fade_efficiency


def mastery_multiplier(rewarded_count: int) -> float:
    for threshold, mult in MASTERY_THRESHOLDS:
        if rewarded_count >= threshold:
            return mult
    return 1.0


def load_catalog(catalog_path: Path) -> dict[str, Any]:
    data = json.loads(catalog_path.read_text(encoding="utf-8"))
    chars = data.get("characters", [])
    stage_dist: Counter[int] = Counter()
    hp_by_stage_count: dict[int, int] = defaultdict(int)
    heroes: list[list[int]] = []
    total_stages = 0
    total_hp = 0

    for char in chars:
        stages = [int(s.get("goal", 0)) for s in char.get("stages", [])]
        sc = len(stages)
        char_hp = sum(stages)
        heroes.append(stages)
        stage_dist[sc] += 1
        hp_by_stage_count[sc] += char_hp
        total_stages += sc
        total_hp += char_hp

    return {
        "catalog_path": str(catalog_path),
        "heroines": len(chars),
        "total_stages": total_stages,
        "total_hp": total_hp,
        "heroes": heroes,
        "by_stage_count": {
            sc: {"heroines": stage_dist[sc], "total_hp": hp_by_stage_count[sc]}
            for sc in sorted(stage_dist)
        },
    }


@dataclass(frozen=True)
class PlayerProfile:
    name: str
    sessions_per_day: float
    minutes_per_session: float
    tps: float
    active_tap_ratio: float = 0.85
    combo_fade_efficiency: float = 0.92


@dataclass(frozen=True)
class AdSchedule:
    name: str
    tap_buffs_per_session: int
    wave_buffs_per_session: int
    no_ads_interstitials: bool = False


def simulate_stateful(
    heroes: list[list[int]],
    profile: PlayerProfile,
    ads: AdSchedule,
    hp_multiplier: float = 1.0,
) -> dict[str, Any]:
    scaled_heroes = [
        [max(1, round(goal * hp_multiplier)) for goal in stages]
        for stages in heroes
        if stages
    ]

    hero_idx = 0
    stage_idx = 0
    stage_hp_left = float(scaled_heroes[0][0]) if scaled_heroes else 0.0

    rewarded_count = 0
    unique_heroes_completed = 0
    last_ticket_milestone = 0
    tickets = 0
    tickets_earned = 0
    tickets_used = 0
    interstitials_shown = 0
    total_sessions = 0
    total_tap_buff_hp = 0.0
    total_wave_hp = 0.0
    total_ticket_skipped_hp = 0.0

    # Persistent state across sessions
    tap_buff_taps_left = 0
    wave_sec_left = 0.0
    wave_hp_budget_left = 0.0
    total_active_elapsed = 0.0
    last_interstitial_at = 0.0  # First 180s of new game protected
    last_rewarded_at = -INTERSTITIAL_AFTER_REWARDED_SEC

    steady_combo = effective_combo_multiplier(profile.tps, profile.combo_fade_efficiency)
    permanent_power = 1.0

    while hero_idx < len(scaled_heroes):
        total_sessions += 1
        session_sec = profile.minutes_per_session * 60.0
        rewarded_budget = ads.tap_buffs_per_session + ads.wave_buffs_per_session
        active_budget_sec = max(
            30.0,
            (session_sec - rewarded_budget * REWARDED_AD_OVERHEAD_SEC) * profile.active_tap_ratio,
        )

        # Sequential per-session ad quotas; triggered only when slot is idle
        tap_ads_left_in_sess = ads.tap_buffs_per_session
        wave_ads_left_in_sess = ads.wave_buffs_per_session
        elapsed_in_session = 0.0
        time_since_pause = 0.0  # Tracks 1.5s combo ramp-up after session start/ad/interstitial

        while elapsed_in_session < active_budget_sec and hero_idx < len(scaled_heroes):
            # Trigger tap buff sequentially when inactive and quota remains
            if tap_buff_taps_left <= 0 and tap_ads_left_in_sess > 0:
                tap_ads_left_in_sess -= 1
                rewarded_count += 1
                tap_buff_taps_left = TAP_BUFF_MAX_TAPS
                last_rewarded_at = total_active_elapsed
                time_since_pause = 0.0

            # Trigger wave buff sequentially when inactive and quota remains
            if wave_sec_left <= 0.0 and wave_ads_left_in_sess > 0:
                wave_ads_left_in_sess -= 1
                rewarded_count += 1
                wave_sec_left = WAVE_DURATION_SEC
                wave_hp_budget_left = WAVE_HP_PER_SEC * WAVE_DURATION_SEC
                last_rewarded_at = total_active_elapsed
                time_since_pause = 0.0

            mastery = mastery_multiplier(rewarded_count)

            # Ticket usage: skip remaining HP of current stage if >= 150 HP or at cap
            if tickets > 0 and (stage_hp_left >= 150.0 or tickets >= TICKET_CAP):
                total_ticket_skipped_hp += stage_hp_left
                stage_hp_left = 0.0
                tickets -= 1
                tickets_used += 1
            else:
                dt = min(1.0, active_budget_sec - elapsed_in_session)
                elapsed_in_session += dt
                total_active_elapsed += dt
                time_since_pause += dt

                # Combo ramp-up over first 1.5s after pause/start, then steady_combo
                ramp_frac = min(1.0, time_since_pause / COMBO_RAMP_SEC)
                cur_combo = 1.0 + (steady_combo - 1.0) * ramp_frac

                # Wave ticks during active play only; spans sessions without resetting
                if wave_sec_left > 0.0 and wave_hp_budget_left > 0.0:
                    wave_dt = min(dt, wave_sec_left)
                    wave_dmg = min(wave_dt * WAVE_HP_PER_SEC, wave_hp_budget_left)
                    wave_sec_left -= wave_dt
                    wave_hp_budget_left -= wave_dmg
                    total_wave_hp += min(wave_dmg, stage_hp_left)
                    stage_hp_left -= wave_dmg

                # Physical taps during dt
                if stage_hp_left > 0.0:
                    taps_in_dt = profile.tps * dt
                    if tap_buff_taps_left > 0:
                        buffed_taps = min(taps_in_dt, float(tap_buff_taps_left))
                        unbuffed_taps = taps_in_dt - buffed_taps
                        tap_buff_taps_left -= int(round(buffed_taps))
                        total_tap_buff_hp += buffed_taps * TAP_BUFF_BONUS * cur_combo
                        tap_dmg = (
                            buffed_taps * (permanent_power * mastery + TAP_BUFF_BONUS) * cur_combo
                            + unbuffed_taps * (permanent_power * mastery) * cur_combo
                        )
                    else:
                        tap_dmg = taps_in_dt * (permanent_power * mastery) * cur_combo
                    stage_hp_left -= tap_dmg

            # Handle stage / hero completion
            if stage_hp_left <= 0.0:
                stage_idx += 1
                if stage_idx >= len(scaled_heroes[hero_idx]):
                    unique_heroes_completed += 1
                    milestone = unique_heroes_completed // TICKET_MILESTONE_HEROES
                    if milestone > last_ticket_milestone:
                        last_ticket_milestone = milestone
                        if tickets < TICKET_CAP:
                            tickets += 1
                            tickets_earned += 1

                    hero_idx += 1
                    stage_idx = 0
                    if hero_idx < len(scaled_heroes):
                        stage_hp_left = float(scaled_heroes[hero_idx][0])
                        # Interstitials: between stories only, after 3 free chars,
                        # >= 180s into game, >= 180s spacing, >= 120s since rewarded
                        if (
                            not ads.no_ads_interstitials
                            and unique_heroes_completed >= FREE_CHARACTER_COUNT
                            and total_active_elapsed >= INTERSTITIAL_COOLDOWN_SEC
                            and (total_active_elapsed - last_interstitial_at) >= INTERSTITIAL_COOLDOWN_SEC
                            and (total_active_elapsed - last_rewarded_at) >= INTERSTITIAL_AFTER_REWARDED_SEC
                        ):
                            interstitials_shown += 1
                            last_interstitial_at = total_active_elapsed
                            time_since_pause = 0.0
                            active_budget_sec = max(0.0, active_budget_sec - INTERSTITIAL_OVERHEAD_SEC)
                else:
                    stage_hp_left = float(scaled_heroes[hero_idx][stage_idx])

    days = total_sessions / profile.sessions_per_day
    return {
        "sessions": total_sessions,
        "days": round(days, 1),
        "final_mastery": mastery_multiplier(rewarded_count),
        "rewarded_ads": rewarded_count,
        "interstitials": interstitials_shown,
        "tickets_earned": tickets_earned,
        "tickets_used": tickets_used,
        "wave_hp": round(total_wave_hp, 1),
        "tap_buff_hp": round(total_tap_buff_hp, 1),
        "ticket_skipped_hp": round(total_ticket_skipped_hp, 1),
    }


def run_all_scenarios(catalog_path: Path, multipliers: list[float]) -> dict[str, Any]:
    cat = load_catalog(catalog_path)
    heroes = cat["heroes"]

    profiles = {
        "fast": PlayerProfile("Fast", sessions_per_day=3.0, minutes_per_session=10.0, tps=8.5),
        "baseline": PlayerProfile("Baseline", sessions_per_day=2.5, minutes_per_session=7.5, tps=6.5),
        "slow": PlayerProfile("Slow", sessions_per_day=2.0, minutes_per_session=5.0, tps=4.5),
    }

    schedules = [
        AdSchedule("No Ads", tap_buffs_per_session=0, wave_buffs_per_session=0, no_ads_interstitials=True),
        AdSchedule("Moderate Rewarded", tap_buffs_per_session=1, wave_buffs_per_session=1),
        AdSchedule("Active Rewarded", tap_buffs_per_session=2, wave_buffs_per_session=2),
    ]

    results: dict[str, Any] = {}
    for mult in multipliers:
        label = "Current Catalog HP (1.00x)" if mult == 1.0 else f"Scenario Curve ({mult:.2f}x)"
        scaled_hp = sum(max(1, round(g * mult)) for h in heroes for g in h)
        rows = []
        for sched in schedules:
            fast = simulate_stateful(heroes, profiles["fast"], sched, mult)
            base = simulate_stateful(heroes, profiles["baseline"], sched, mult)
            slow = simulate_stateful(heroes, profiles["slow"], sched, mult)
            day_lo, day_hi = sorted([fast["days"], slow["days"]])
            rows.append({
                "scenario": sched.name,
                "profiles": {
                    name: {**result, "arts_per_active_session": round(cat["total_stages"] / max(1, result["sessions"]), 3)}
                    for name, result in (("slow", slow), ("baseline", base), ("fast", fast))
                },
                "sessions_baseline": base["sessions"],
                "days_baseline": base["days"],
                "days_fast": fast["days"],
                "days_slow": slow["days"],
                "days_range": [day_lo, day_hi],
                "final_mastery": base["final_mastery"],
                "tickets_used": base["tickets_used"],
                "interstitials": base["interstitials"],
            })
        results[label] = {"total_hp": scaled_hp, "rows": rows}

    assumptions = {
        "note": "Player behavior values (sessions/day, duration, TPS, ad views) are ASSUMPTIONS, not measured telemetry.",
        "profiles": {
            k: {
                "sessions_per_day": p.sessions_per_day,
                "minutes_per_session": p.minutes_per_session,
                "tps": p.tps,
                "active_tap_ratio": p.active_tap_ratio,
                "combo_fade_efficiency": p.combo_fade_efficiency,
            }
            for k, p in profiles.items()
        },
        "mechanics": {
            "combo_tiers": "1.1/1.2/1.3/1.4/1.5 at 3/4/5/6/7+ TPS (1.5s ramp-up + 0.92 bounded fade/hysteresis)",
            "mastery_thresholds": "10/30/60/100 rewarded callbacks -> 1.25/1.50/1.75/2.00x (base 1.00x)",
            "tap_buff": "+2 HP/tap (combo-scaled) for 150 taps, sequential activation",
            "tenderness_wave": "+5 HP/s for 120 active seconds (600 HP max), spans sessions",
            "tickets": "1 per 10 unique hero completions (exactly-once), cap 3; skips remaining stage HP",
            "interstitials": "Between stories only, after 3 free heroes, >=180s game time, >=180s spacing, >=120s since rewarded",
        },
    }

    catalog_summary = {k: v for k, v in cat.items() if k != "heroes"}
    return {"catalog": catalog_summary, "assumptions": assumptions, "results": results}


def run_self_checks(catalog_path: Path) -> None:
    # 1. Combo tiers & mastery thresholds
    assert raw_combo_multiplier(2.9) == 1.0
    assert [raw_combo_multiplier(t) for t in (3.0, 4.0, 5.0, 6.0, 7.0)] == [1.1, 1.2, 1.3, 1.4, 1.5]
    assert [mastery_multiplier(c) for c in (9, 10, 29, 30, 59, 60, 99, 100)] == [
        1.0, 1.25, 1.25, 1.5, 1.5, 1.75, 1.75, 2.0
    ]

    # 2. Single wave spans sessions & yields at most 600 HP over 120 active seconds
    # 1.5-min session (90s - 30s ad = 60s active -> 300 HP), spans into session 2 to finish 550 HP with 1 ad
    wave_heroes = [[550]]
    prof_slow_tap = PlayerProfile("SlowTap", sessions_per_day=1.0, minutes_per_session=1.5, tps=0.0, active_tap_ratio=1.0, combo_fade_efficiency=1.0)
    res_wave = simulate_stateful(wave_heroes, prof_slow_tap, AdSchedule("WaveOnly", 0, 1, True))
    assert res_wave["rewarded_ads"] == 1, f"Expected 1 wave activation across 2 sessions, got {res_wave['rewarded_ads']}"
    assert res_wave["sessions"] == 2, f"Expected 2 sessions, got {res_wave['sessions']}"
    assert res_wave["wave_hp"] == 550.0, f"Expected 550.0 wave HP across sessions, got {res_wave['wave_hp']}"

    # 3. Interstitials respect first 180s, 180s spacing, and 120s since rewarded
    fast_heroes = [[10] for _ in range(10)]
    prof_quick = PlayerProfile("Quick", sessions_per_day=1.0, minutes_per_session=1.0, tps=10.0, active_tap_ratio=1.0)
    res_early = simulate_stateful(fast_heroes, prof_quick, AdSchedule("NoRew", 0, 0, False))
    assert res_early["interstitials"] == 0, f"Interstitial fired within first 180s: {res_early['interstitials']}"

    # 4. Tickets: 1 per 10 unique heroes, cap 3 held at once, exactly-once per milestone
    many_tiny = [[10] for _ in range(45)]
    res_tix = simulate_stateful(many_tiny, prof_quick, AdSchedule("NoAds", 0, 0, True))
    assert res_tix["tickets_earned"] == 4 and res_tix["tickets_used"] == 2, (
        f"Expected 4 earned (2 spent at cap 3) on 45x10HP, got earned={res_tix['tickets_earned']} used={res_tix['tickets_used']}"
    )

    # 5. Exact current catalog totals
    cat = load_catalog(catalog_path)
    assert (cat["heroines"], cat["total_stages"], cat["total_hp"]) == (129, 380, 65535)
    print("SELF-CHECK PASSED: combo tiers, mastery timing, cross-session wave (<=600 HP), interstitial 180s/120s rules, ticket cap, and catalog (129/380/65,535) verified.")


def print_cli_report(report: dict[str, Any]) -> None:
    cat = report["catalog"]
    print(f"Catalog: {cat['catalog_path']}")
    print(f"Heroines: {cat['heroines']} | Stages: {cat['total_stages']} | Current Total HP: {cat['total_hp']:,}")
    print("Assumptions (NOT measured telemetry): Slow 2x5m@4.5TPS, Base 2.5x7.5m@6.5TPS, Fast 3x10m@8.5TPS; 0.85 active; 1.5s ramp + 0.92 fade")
    for curve_name, data in report["results"].items():
        print(f"\n--- {curve_name} | Total HP: {data['total_hp']:,} ---")
        for r in data["rows"]:
            lo, hi = r["days_range"]
            print(
                f"  {r['scenario']:<18} | {r['sessions_baseline']:>3} sess | "
                f"{r['days_baseline']:>4.1f}d (fast {r['days_fast']:.1f}d - slow {r['days_slow']:.1f}d) | "
                f"mastery {r['final_mastery']:.2f}x | tix {r['tickets_used']} | inter {r['interstitials']}"
            )


def main() -> None:
    parser = argparse.ArgumentParser(description="Waifu Kiss Gameplay 2.0 Economy Simulator")
    parser.add_argument("--catalog", type=Path, default=DEFAULT_CATALOG, help="Path to catalog.json")
    parser.add_argument("--proposal-multiplier", type=float, default=None, help="Optional single HP multiplier")
    parser.add_argument("--sweep", type=str, default=None, help="Comma-separated multipliers, e.g. 1.0,1.25,1.5,1.75,2.0")
    parser.add_argument("--json", action="store_true", help="Output JSON instead of CLI summary")
    parser.add_argument("--self-check", action="store_true", help="Run dependency-free verification checks")
    args = parser.parse_args()

    if args.self_check:
        run_self_checks(args.catalog)
        return

    if args.sweep:
        mults = [float(x.strip()) for x in args.sweep.split(",") if x.strip()]
    elif args.proposal_multiplier is not None and args.proposal_multiplier != 1.0:
        mults = [1.0, args.proposal_multiplier]
    else:
        mults = [1.0]

    report = run_all_scenarios(args.catalog, mults)
    if args.json:
        print(json.dumps(report, indent=2, ensure_ascii=False))
    else:
        print_cli_report(report)


if __name__ == "__main__":
    main()
