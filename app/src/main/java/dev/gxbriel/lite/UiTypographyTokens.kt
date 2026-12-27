package dev.gxbriel.lite

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Shared typography roles. We use only the shipped Rubik 400/500/700 faces. */
internal object UiTypographyTokens {
    val screenTitle = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold
    )
    val dialogTitle = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold
    )
    val sectionTitle = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold
    )
    val primaryButton = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold
    )
    val secondaryButton = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium
    )
    val body = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    )
    val settingLabel = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium
    )
    val caption = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    )
    val statisticValue = TextStyle(
        fontFamily = RubikFontFamily,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold
    )
}
