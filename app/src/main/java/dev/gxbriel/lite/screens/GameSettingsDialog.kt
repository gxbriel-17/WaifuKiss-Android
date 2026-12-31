package dev.gxbriel.lite.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gxbriel.lite.BackgroundMusic
import dev.gxbriel.lite.BuildConfig
import dev.gxbriel.lite.GameDialog
import dev.gxbriel.lite.GameDialogIcon
import dev.gxbriel.lite.GameStore
import dev.gxbriel.lite.HapticEngine
import dev.gxbriel.lite.Ink
import dev.gxbriel.lite.MasteryConfig
import dev.gxbriel.lite.MusicVolumeSlider
import dev.gxbriel.lite.Muted
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.SettingToggleRow
import dev.gxbriel.lite.SoundEffects
import dev.gxbriel.lite.UiTypographyTokens

@Composable
internal fun GameSettingsDialog(
    store: GameStore,
    sfx: SoundEffects,
    music: BackgroundMusic,
    accent: Color,
    onDismiss: () -> Unit
) {
    GameDialog(
        onDismissRequest = onDismiss,
        title = "Настройки",
        accent = accent,
        icon = GameDialogIcon.Settings,
        confirmLabel = "Готово",
        onConfirm = onDismiss,
        hapticsEnabled = store.haptics,
        reducedEffects = store.reducedEffects,
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Panel.copy(alpha = 0.70f),
                                    Ink.copy(alpha = 0.52f)
                                )
                            )
                        )
                        .border(1.dp, Paper.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Отклик и звук",
                        style = UiTypographyTokens.sectionTitle,
                        color = accent,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    SettingToggleRow(
                        label = "Вибрация при касании",
                        checked = store.haptics,
                        onCheckedChange = store::setHapticsEnabled,
                        accent = accent,
                        paper = Paper,
                        muted = Muted,
                        ink = Ink,
                        panel = Panel,
                        hapticsEnabled = store.haptics,
                        reducedEffects = store.reducedEffects
                    )
                    SettingToggleRow(
                        label = "Звуки при касании",
                        checked = store.sounds,
                        onCheckedChange = store::setSoundsEnabled,
                        accent = accent,
                        paper = Paper,
                        muted = Muted,
                        ink = Ink,
                        panel = Panel,
                        hapticsEnabled = store.haptics,
                        reducedEffects = store.reducedEffects
                    )
                    SettingToggleRow(
                        label = "Голосовые реакции",
                        checked = store.voiceEnabled,
                        onCheckedChange = store::updateVoiceEnabled,
                        accent = accent,
                        paper = Paper,
                        muted = Muted,
                        ink = Ink,
                        panel = Panel,
                        hapticsEnabled = store.haptics,
                        reducedEffects = store.reducedEffects
                    )
                    Column(
                        modifier = Modifier.padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Громкость голоса",
                                style = UiTypographyTokens.caption,
                                color = if (store.voiceEnabled) Muted else Muted.copy(alpha = 0.55f)
                            )
                            Text(
                                "${(store.voiceVolume * 100).toInt()}%",
                                style = UiTypographyTokens.caption,
                                color = if (store.voiceEnabled) Paper else Muted
                            )
                        }
                        val sliderCtx = LocalContext.current
                        val sliderHaptic = remember(sliderCtx) { HapticEngine(sliderCtx) }
                        var lastStep by remember { mutableIntStateOf((store.voiceVolume * 20).toInt()) }
                        MusicVolumeSlider(
                            value = store.voiceVolume,
                            enabled = store.voiceEnabled,
                            onValueChange = {
                                val step = (it * 20).toInt()
                                if (step != lastStep) {
                                    lastStep = step
                                    if (store.haptics) sliderHaptic.sliderTick()
                                }
                                store.updateVoiceVolume(it)
                                sfx.setVoiceVolume(it)
                            },
                            onValueChangeFinished = store::persistVoiceVolume,
                            accent = accent,
                            paper = Paper,
                            ink = Ink,
                            reducedEffects = store.reducedEffects
                        )
                    }
                    SettingToggleRow(
                        label = "Фоновая музыка",
                        checked = store.musicEnabled,
                        onCheckedChange = {
                            store.updateMusicEnabled(it)
                            music.setEnabled(it)
                        },
                        accent = accent,
                        paper = Paper,
                        muted = Muted,
                        ink = Ink,
                        panel = Panel,
                        hapticsEnabled = store.haptics,
                        reducedEffects = store.reducedEffects
                    )
                    Column(
                        modifier = Modifier.padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Громкость музыки",
                                style = UiTypographyTokens.caption,
                                color = if (store.musicEnabled) Muted else Muted.copy(alpha = 0.55f)
                            )
                            Text(
                                "${(store.musicVolume * 100).toInt()}%",
                                style = UiTypographyTokens.caption,
                                color = if (store.musicEnabled) Paper else Muted
                            )
                        }
                        val sliderCtx = LocalContext.current
                        val sliderHaptic = remember(sliderCtx) { HapticEngine(sliderCtx) }
                        var lastStep by remember { mutableIntStateOf((store.musicVolume * 20).toInt()) }
                        MusicVolumeSlider(
                            value = store.musicVolume,
                            enabled = store.musicEnabled,
                            onValueChange = {
                                val step = (it * 20).toInt()
                                if (step != lastStep) {
                                    lastStep = step
                                    if (store.haptics) sliderHaptic.sliderTick()
                                }
                                store.updateMusicVolume(it)
                                music.setVolume(it)
                            },
                            onValueChangeFinished = store::persistMusicVolume,
                            accent = accent,
                            paper = Paper,
                            ink = Ink,
                            reducedEffects = store.reducedEffects
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Panel.copy(alpha = 0.70f),
                                    Ink.copy(alpha = 0.52f)
                                )
                            )
                        )
                        .border(1.dp, Paper.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Производительность",
                        style = UiTypographyTokens.sectionTitle,
                        color = accent,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                    SettingToggleRow(
                        label = "Упрощённый режим",
                        checked = store.reducedEffects,
                        onCheckedChange = store::setReducedEffectsEnabled,
                        accent = accent,
                        paper = Paper,
                        muted = Muted,
                        ink = Ink,
                        panel = Panel,
                        hapticsEnabled = store.haptics,
                        reducedEffects = store.reducedEffects
                    )
                    Text(
                        text = if (store.reducedEffects) {
                            "Отключает частицы, сложные тени, динамический туман и волны комбо для плавной работы на слабых устройствах."
                        } else {
                            "Полноценные Jelly-эффекты, частицы, объёмный туман и анимации."
                        },
                        style = UiTypographyTokens.caption,
                        color = Muted,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }

                val rewardedViews = store.masteryCount
                val currentMultiplier = MasteryConfig.multiplierLabelForViews(rewardedViews)
                val nextTier = MasteryConfig.nextTier(rewardedViews)
                val tierProgress = MasteryConfig.progressFraction(rewardedViews)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Panel.copy(alpha = 0.60f),
                                    Ink.copy(alpha = 0.52f)
                                )
                            )
                        )
                        .border(1.dp, Paper.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Мастерство касания",
                            style = UiTypographyTokens.sectionTitle,
                            color = accent
                        )
                        Text(
                            currentMultiplier,
                            style = UiTypographyTokens.statisticValue,
                            color = Color(0xFFFFC66D)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            if (nextTier != null) {
                                "Просмотров: $rewardedViews · до ${nextTier.label} осталось ${nextTier.viewsRequired - rewardedViews}"
                            } else {
                                "Просмотров: $rewardedViews · Максимум достигнут"
                            },
                            color = Muted,
                            style = UiTypographyTokens.caption
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(CircleShape)
                                .background(Ink.copy(alpha = 0.82f))
                                .border(1.dp, Paper.copy(alpha = 0.08f), CircleShape)
                        ) {
                            val clamped = tierProgress.coerceIn(0f, 1f)
                            if (clamped > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(clamped)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.horizontalGradient(
                                                colors = listOf(accent.copy(alpha = 0.80f), accent)
                                            )
                                        )
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MasteryConfig.tiers.forEach { tier ->
                            val unlocked = rewardedViews >= tier.viewsRequired
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            colors = if (unlocked) {
                                                listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.08f))
                                            } else {
                                                listOf(Panel.copy(alpha = 0.55f), Ink.copy(alpha = 0.65f))
                                            }
                                        )
                                    )
                                    .border(
                                        1.dp,
                                        if (unlocked) accent.copy(alpha = 0.55f) else Paper.copy(alpha = 0.08f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = if (unlocked) Icons.Rounded.Check else Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = if (unlocked) accent else Muted
                                )
                                Text(
                                    text = tier.label,
                                    color = if (unlocked) Paper else Muted,
                                    style = UiTypographyTokens.caption
                                )
                                Text(
                                    text = "${tier.viewsRequired}",
                                    color = Muted,
                                    style = UiTypographyTokens.caption.copy(fontSize = 10.sp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Сохранение на устройстве",
                        color = Muted,
                        style = UiTypographyTokens.caption
                    )
                    val buildStamp = buildString {
                        append("v")
                        append(BuildConfig.VERSION_NAME)
                        append(" (")
                        append(BuildConfig.VERSION_CODE)
                        append(") · ")
                        append(BuildConfig.GIT_SHA)
                        if (BuildConfig.GIT_DIRTY) append("*")
                    }
                    Text(
                        text = buildStamp,
                        color = Muted.copy(alpha = 0.72f),
                        style = UiTypographyTokens.caption.copy(fontSize = 11.sp)
                    )
                }
                Text(
                    "Спасибо за поддержку! Вы помогаете нам выпускать обновления и новые истории.",
                    style = UiTypographyTokens.caption,
                    color = Muted.copy(alpha = 0.80f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    )
}
