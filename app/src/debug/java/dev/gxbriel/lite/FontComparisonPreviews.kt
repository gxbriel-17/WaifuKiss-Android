package dev.gxbriel.lite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalTextApi::class)
internal val NunitoFontFamily = FontFamily(
    Font(R.font.nunito_wght, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.nunito_wght, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.nunito_wght, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

@OptIn(ExperimentalTextApi::class)
internal val OnestFontFamily = FontFamily(
    Font(R.font.onest_wght, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.onest_wght, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.onest_wght, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

private fun typographyFor(fontFamily: FontFamily): Typography {
    val base = RubikTypography
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = fontFamily)
    )
}

private val PreviewBg = Color(0xFF1A1624)
private val PreviewCardBg = Color(0xFF292432)
private val PreviewAccent = Color(0xFFFF6EB4)
private val PreviewGold = Color(0xFFFFD166)
private val PreviewPaper = Color(0xFFFDF8FF)
private val PreviewMuted = Color(0xFFB8ADC4)

private val PreviewCandidates = listOf(
    Character(
        id = "akari",
        name = "Акари",
        subtitle = "Утренний свет",
        color = 0xFFFF6EB4,
        stages = listOf(Stage("Сцена 1", 50), Stage("Сцена 2", 100), Stage("Сцена 3", 150))
    ),
    Character(
        id = "yuki",
        name = "Юки",
        subtitle = "Зимняя искра",
        color = 0xFF7B9EFF,
        stages = listOf(Stage("Сцена 1", 60), Stage("Сцена 2", 120))
    ),
    Character(
        id = "hana",
        name = "Хана",
        subtitle = "Вечерний сад",
        color = 0xFFFFD166,
        stages = listOf(Stage("Сцена 1", 80), Stage("Сцена 2", 160), Stage("Сцена 3", 240), Stage("Сцена 4", 320))
    )
)

@Composable
private fun FontComparisonWrapper(
    label: String,
    fontFamily: FontFamily,
    content: @Composable () -> Unit
) {
    MaterialTheme(typography = typographyFor(fontFamily)) {
        Surface(color = PreviewBg) {
            Column(
                modifier = Modifier
                    .width(360.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Шрифт: $label · Ёё 0123456789 % ×",
                    style = MaterialTheme.typography.labelMedium,
                    color = PreviewGold
                )
                content()
            }
        }
    }
}

@Composable
private fun HomeScreenSample() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(PreviewCardBg)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Preserves hand-lettered logo font
        Text(
            text = "Waifu Kiss",
            fontFamily = FontFamily.Cursive,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            color = PreviewAccent
        )
        Text(
            text = "Коллекция героинь: 3 / 12",
            style = MaterialTheme.typography.bodyMedium,
            color = PreviewMuted
        )
        JellyButton(
            onClick = {},
            modifier = Modifier.fillMaxWidth().height(52.dp),
            accent = PreviewAccent
        ) {
            Text(
                text = "Играть",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PreviewPaper
            )
        }
        JellyButton(
            onClick = {},
            modifier = Modifier.fillMaxWidth().height(46.dp),
            style = JellyButtonStyle.Secondary,
            accent = PreviewAccent
        ) {
            Text(
                text = "Галерея",
                style = MaterialTheme.typography.labelLarge,
                color = PreviewPaper
            )
        }
    }
}

@Composable
private fun GameplayScreenSample() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(PreviewCardBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Акари · Этап 2/3",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PreviewPaper
            )
            Text(
                text = "62%",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = PreviewGold
            )
        }
        LinearProgressIndicator(
            progress = { 0.62f },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = PreviewAccent,
            trackColor = Color(0x33FFFFFF)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Preserves Liquid Combo custom display style
            Text(
                text = "×1.2",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = PreviewGold
            )
            Text(
                text = "124 / 200 касаний",
                style = MaterialTheme.typography.bodyMedium,
                color = PreviewMuted
            )
        }
    }
}

@Composable
private fun SettingsSample() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(PreviewCardBg)
            .border(1.dp, PreviewAccent.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Настройки",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = PreviewPaper
        )

        Text(
            text = "ЗВУК И ЭФФЕКТЫ",
            style = MaterialTheme.typography.labelSmall,
            color = PreviewMuted
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Музыка", style = MaterialTheme.typography.bodyMedium, color = PreviewPaper)
            Text("65%", style = MaterialTheme.typography.bodyMedium, color = PreviewMuted)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Звуковые эффекты", style = MaterialTheme.typography.bodyMedium, color = PreviewPaper)
            Text("80%", style = MaterialTheme.typography.bodyMedium, color = PreviewMuted)
        }
        Text(
            text = "Меньше эффектов · Уменьшает количество анимаций",
            style = MaterialTheme.typography.bodySmall,
            color = PreviewMuted
        )

        Text(
            text = "ПОДДЕРЖКА ИГРЫ",
            style = MaterialTheme.typography.labelSmall,
            color = PreviewMuted
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF211D2A))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Мастерство касания",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = PreviewPaper
                    )
                    Text(
                        text = "Постоянная сила",
                        style = MaterialTheme.typography.labelSmall,
                        color = PreviewMuted
                    )
                }
                Text(
                    text = "×1.25",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = PreviewGold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val tiers = listOf(
                    Triple("×1.25", "10", true),
                    Triple("×1.5", "30", false),
                    Triple("×1.75", "60", false),
                    Triple("×2", "100", false)
                )
                tiers.forEach { (mult, count, unlocked) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (unlocked) Color(0x44FFD166) else Color(0x18FFFFFF))
                            .border(
                                1.dp,
                                if (unlocked) PreviewGold else Color(0x28FFFFFF),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = mult,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (unlocked) PreviewGold else PreviewPaper
                        )
                        Text(
                            text = count,
                            style = MaterialTheme.typography.labelSmall,
                            color = PreviewMuted
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Просмотрено рекламы", style = MaterialTheme.typography.labelSmall, color = PreviewMuted)
                Text("23 / 30", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = PreviewAccent)
            }
            LinearProgressIndicator(
                progress = { 23f / 30f },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = PreviewAccent,
                trackColor = Color(0x33FFFFFF)
            )
            Text(
                text = "Ещё 7 просмотров до ×1.5",
                style = MaterialTheme.typography.labelSmall,
                color = PreviewMuted
            )
        }

        JellyButton(
            onClick = {},
            modifier = Modifier.fillMaxWidth().height(44.dp),
            accent = PreviewAccent
        ) {
            Text("Готово", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = PreviewPaper)
        }
    }
}

@Composable
private fun TicketPopupSample() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0xFF393047), Color(0xFF211D2A)))
            )
            .border(1.dp, PreviewAccent.copy(alpha = 0.72f), RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Билеты",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = PreviewPaper
        )
        TicketPopupContent(
            tickets = 1,
            completedInMilestone = 2,
            characterName = "Акари",
            stageNumber = 2,
            totalStages = 3,
            useMode = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            JellyButton(
                onClick = {},
                modifier = Modifier.weight(1f).height(44.dp),
                style = JellyButtonStyle.Secondary,
                accent = PreviewAccent
            ) {
                Text("Отмена", style = MaterialTheme.typography.labelLarge, color = PreviewPaper)
            }
            JellyButton(
                onClick = {},
                modifier = Modifier.weight(1f).height(44.dp),
                accent = PreviewAccent
            ) {
                Text("Использовать", style = MaterialTheme.typography.labelLarge, color = PreviewPaper)
            }
        }
    }
}

@Composable
private fun NextHeroSample() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(PreviewCardBg)
            .padding(14.dp)
    ) {
        NextHeroSelectionBody(
            candidates = PreviewCandidates,
            selectedId = PreviewCandidates.first().id,
            onSelect = {}
        )
    }
}

@Preview(name = "Home - Rubik", showBackground = true)
@Composable
private fun PreviewHomeRubik() = FontComparisonWrapper("Rubik", RubikFontFamily) { HomeScreenSample() }

@Preview(name = "Home - Nunito", showBackground = true)
@Composable
private fun PreviewHomeNunito() = FontComparisonWrapper("Nunito", NunitoFontFamily) { HomeScreenSample() }

@Preview(name = "Home - Onest", showBackground = true)
@Composable
private fun PreviewHomeOnest() = FontComparisonWrapper("Onest", OnestFontFamily) { HomeScreenSample() }

@Preview(name = "Gameplay - Rubik", showBackground = true)
@Composable
private fun PreviewGameplayRubik() = FontComparisonWrapper("Rubik", RubikFontFamily) { GameplayScreenSample() }

@Preview(name = "Gameplay - Nunito", showBackground = true)
@Composable
private fun PreviewGameplayNunito() = FontComparisonWrapper("Nunito", NunitoFontFamily) { GameplayScreenSample() }

@Preview(name = "Gameplay - Onest", showBackground = true)
@Composable
private fun PreviewGameplayOnest() = FontComparisonWrapper("Onest", OnestFontFamily) { GameplayScreenSample() }

@Preview(name = "Settings - Rubik", showBackground = true)
@Composable
private fun PreviewSettingsRubik() = FontComparisonWrapper("Rubik", RubikFontFamily) { SettingsSample() }

@Preview(name = "Settings - Nunito", showBackground = true)
@Composable
private fun PreviewSettingsNunito() = FontComparisonWrapper("Nunito", NunitoFontFamily) { SettingsSample() }

@Preview(name = "Settings - Onest", showBackground = true)
@Composable
private fun PreviewSettingsOnest() = FontComparisonWrapper("Onest", OnestFontFamily) { SettingsSample() }

@Preview(name = "Ticket Popup - Rubik", showBackground = true)
@Composable
private fun PreviewTicketRubik() = FontComparisonWrapper("Rubik", RubikFontFamily) { TicketPopupSample() }

@Preview(name = "Ticket Popup - Nunito", showBackground = true)
@Composable
private fun PreviewTicketNunito() = FontComparisonWrapper("Nunito", NunitoFontFamily) { TicketPopupSample() }

@Preview(name = "Ticket Popup - Onest", showBackground = true)
@Composable
private fun PreviewTicketOnest() = FontComparisonWrapper("Onest", OnestFontFamily) { TicketPopupSample() }

@Preview(name = "Next Hero - Rubik", showBackground = true)
@Composable
private fun PreviewNextHeroRubik() = FontComparisonWrapper("Rubik", RubikFontFamily) { NextHeroSample() }

@Preview(name = "Next Hero - Nunito", showBackground = true)
@Composable
private fun PreviewNextHeroNunito() = FontComparisonWrapper("Nunito", NunitoFontFamily) { NextHeroSample() }

@Preview(name = "Next Hero - Onest", showBackground = true)
@Composable
private fun PreviewNextHeroOnest() = FontComparisonWrapper("Onest", OnestFontFamily) { NextHeroSample() }
