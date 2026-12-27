package dev.gxbriel.lite

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TicketPearl = Color(0xFFFFF5FA)
private val TicketPearlMuted = Color(0xFFF3D5E6)
private val TicketPink = Color(0xFFFF6FB1)
private val TicketRose = Color(0xFFE0488E)
private val TicketGold = Color(0xFFFFD166)

@Composable
internal fun TicketButton(
    tickets: Int,
    remainingHeroines: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    maxTickets: Int = GameStore.MAX_TICKETS,
    heroinesPerTicket: Int = GameStore.HEROINES_PER_TICKET,
    enabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    reducedEffects: Boolean = false
) {
    val hasTickets = tickets > 0
    val safePerTicket = heroinesPerTicket.coerceAtLeast(1)
    val clampedRemaining = remainingHeroines.coerceIn(0, safePerTicket)
    val progressFraction = ((safePerTicket - clampedRemaining).toFloat() / safePerTicket.toFloat())
        .coerceIn(0f, 1f)
    val progressLabel = when {
        tickets >= maxTickets -> "лимит"
        clampedRemaining == 1 -> "ещё 1"
        else -> "ещё $clampedRemaining"
    }

    JellyButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        style = JellyButtonStyle.Primary,
        palette = JellyButtonPalette.Ticket,
        accent = TicketPink,
        hapticsEnabled = hapticsEnabled,
        reducedEffects = reducedEffects,
        accessibilityLabel = "Билет: $tickets из $maxTickets",
        shape = RoundedCornerShape(15.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.affinity_ticket),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(48.dp)
                    .graphicsLayer {
                        rotationZ = -35f
                        alpha = if (enabled) 1f else 0.72f
                    }
            )

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Билет",
                    color = TicketPearl,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    lineHeight = 12.sp,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "$tickets/$maxTickets",
                    color = if (hasTickets) TicketPearl else TicketPearl.copy(alpha = 0.88f),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    lineHeight = 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(TicketPearl.copy(alpha = 0.28f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(TicketPink, TicketPearl)))
                    )
                }
                Text(
                    text = progressLabel,
                    color = TicketPearl.copy(alpha = 0.92f),
                    fontWeight = FontWeight.Medium,
                    fontSize = 9.sp,
                    lineHeight = 10.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Reusable ticket popup body for GameDialog(body = { ... }).
 */
@Composable
internal fun TicketPopupContent(
    tickets: Int,
    completedInMilestone: Int,
    modifier: Modifier = Modifier,
    maxTickets: Int = GameStore.MAX_TICKETS,
    heroinesPerTicket: Int = GameStore.HEROINES_PER_TICKET,
    characterName: String? = null,
    stageNumber: Int? = null,
    totalStages: Int? = null,
    useMode: Boolean = tickets > 0 && characterName != null && stageNumber != null && totalStages != null
) {
    val safePerTicket = heroinesPerTicket.coerceAtLeast(1)
    val clampedMilestone = completedInMilestone.coerceIn(0, safePerTicket)
    val milestoneFraction = (clampedMilestone.toFloat() / safePerTicket.toFloat()).coerceIn(0f, 1f)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.affinity_ticket),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(220.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            TicketRose.copy(alpha = 0.24f),
                            TicketPink.copy(alpha = 0.16f)
                        )
                    )
                )
                .border(1.dp, TicketPearl.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "В наличии",
                    style = MaterialTheme.typography.labelSmall,
                    color = TicketPearlMuted
                )
                Text(
                    text = "$tickets / $maxTickets",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (tickets > 0) TicketGold else TicketPearl,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "До следующего билета",
                    style = MaterialTheme.typography.labelSmall,
                    color = TicketPearlMuted
                )
                Text(
                    text = "$clampedMilestone / $safePerTicket",
                    style = MaterialTheme.typography.titleMedium,
                    color = TicketPink,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(TicketPearl.copy(alpha = 0.18f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(milestoneFraction)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(TicketPink, TicketGold)))
            )
        }

        Text(
            text = if (useMode) {
                "Потратить 1 билет, чтобы мгновенно завершить этап $stageNumber из $totalStages для $characterName?"
            } else {
                "Билеты выдаются за каждые $safePerTicket завершённых героинь (макс. $maxTickets) и мгновенно завершают этап."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TicketPearl.copy(alpha = 0.94f),
            textAlign = TextAlign.Center
        )

        if (tickets >= maxTickets) {
            Text(
                text = if (clampedMilestone == safePerTicket - 1) {
                    "Следующая героиня принесёт билет — он сгорит, пока инвентарь полон."
                } else {
                    "Инвентарь полон: следующий заработанный билет сгорит, пока не освободится место."
                },
                style = MaterialTheme.typography.labelSmall,
                color = TicketGold,
                textAlign = TextAlign.Center
            )
        }
    }
}
