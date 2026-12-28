"""Approved recommended HP prefixes for content tools."""
HP_CURVE = (100, 160, 210, 250, 285, 315, 340)
HP_DEFAULTS = {n: list(HP_CURVE[:n]) for n in range(1, len(HP_CURVE) + 1)}
