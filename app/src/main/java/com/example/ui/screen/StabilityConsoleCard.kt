package com.example.ui.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.OrganismStabilityReport
import com.example.model.StabilityIntegrationDelta
import com.example.model.StabilityTier
import com.example.ui.components.PixelCard
import com.example.ui.components.RetroButton
import com.example.ui.theme.*
import kotlin.math.ceil

fun stabilityTierColor(tier: StabilityTier): Color = when (tier) {
    StabilityTier.OPTIMAL -> ToxicGreen
    StabilityTier.STRAINED -> ForgeAmber
    StabilityTier.UNSTABLE -> SlagEmber
    StabilityTier.COLLAPSE -> BloodCrimson
}

@Composable
fun OrganismStabilityConsoleCard(
    report: OrganismStabilityReport,
    onStabilize: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tierColor by animateColorAsState(
        targetValue = stabilityTierColor(report.tier),
        animationSpec = tween(durationMillis = 240),
        label = "stability_tier_color"
    )
    val animatedPercent by animateFloatAsState(
        targetValue = report.overallPercent.toFloat(),
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "stability_percent"
    )
    val isCritical = report.tier == StabilityTier.UNSTABLE || report.tier == StabilityTier.COLLAPSE
    val pulseTransition = rememberInfiniteTransition(label = "stability_warn_pulse")
    val warnPulse by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "warn_pulse_alpha"
    )

    val haptics = LocalHapticFeedback.current
    val plan = report.stabilizationPlan
    val litSegments = ceil((animatedPercent / 10f).toDouble()).toInt().coerceIn(0, 10)

    PixelCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stability_console_card"),
        borderColor = if (isCritical) tierColor.copy(alpha = warnPulse) else tierColor.copy(alpha = 0.78f),
        backgroundColor = SurfaceIron
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "🛡️ СТАБІЛЬНІСТЬ СИМБІОЗУ",
                color = BoneIvory,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${report.overallPercent}%",
                    color = tierColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("stability_overall_percent")
                )
                Box(
                    modifier = Modifier
                        .clip(CutCornerShape(3.dp))
                        .background(tierColor.copy(alpha = 0.18f))
                        .border(1.dp, tierColor, CutCornerShape(3.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = report.tier.title,
                        color = tierColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("stability_overall_tier")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 10-segment tactical bio-stability bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("stability_organism_gauge"),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            for (seg in 1..10) {
                val isLit = seg <= litSegments
                val segAlpha = when {
                    !isLit -> 0.16f
                    isCritical && seg == litSegments -> warnPulse
                    else -> 0.92f
                }
                val segColor = when {
                    !isLit -> VoidBlack
                    seg <= 2 -> BloodCrimson
                    seg <= 4 -> SlagEmber
                    seg <= 7 -> ForgeAmber
                    else -> ToxicGreen
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(CutCornerShape(2.dp))
                        .background(if (isLit) segColor.copy(alpha = segAlpha) else VoidBlack)
                        .border(
                            width = 1.dp,
                            color = if (isLit) segColor else BorderMetal.copy(alpha = 0.55f),
                            shape = CutCornerShape(2.dp)
                        )
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = report.tier.riskSummary,
                    color = if (isCritical) tierColor else AshGrey,
                    fontSize = 9.sp,
                    fontWeight = if (isCritical) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = FontFamily.Monospace
                )
                val costSummary = if (plan.stabilityGain > 0) {
                    "Стабілізація: ${plan.biomassCost} Біо / ${plan.scrapCost} Мет → +${plan.stabilityGain}%"
                } else {
                    plan.reasonIfUnavailable ?: "Гілок: ${report.activeBranchCount}"
                }
                Text(
                    text = costSummary,
                    color = if (plan.canStabilize) SanityCyan else AshGrey.copy(alpha = 0.8f),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            RetroButton(
                text = "🩺 СТАБІЛІЗУВАТИ",
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onStabilize()
                },
                enabled = plan.canStabilize,
                color = if (plan.canStabilize) SanityCyan else SurfaceVariantIron,
                textColor = if (plan.canStabilize) VoidBlack else AshGrey,
                testTag = "btn_stabilize_mutations"
            )
        }
    }
}

@Composable
fun StabilityDeltaBadge(
    delta: StabilityIntegrationDelta,
    modifier: Modifier = Modifier
) {
    val afterColor = stabilityTierColor(delta.afterTier)
    val deltaSign = if (delta.deltaPercent > 0) "+${delta.deltaPercent}%" else "${delta.deltaPercent}%"
    val riskTag = when {
        delta.afterTier == StabilityTier.COLLAPSE && delta.beforeTier != StabilityTier.COLLAPSE -> " • ☣️ КОЛАПС"
        delta.afterTier == StabilityTier.UNSTABLE && delta.beforeTier.ordinal < StabilityTier.UNSTABLE.ordinal -> " • ⚠️ РИЗИК"
        delta.deltaPercent > 0 -> " • СИНЕРГІЯ"
        else -> ""
    }
    Row(
        modifier = modifier
            .clip(CutCornerShape(3.dp))
            .background(afterColor.copy(alpha = 0.14f))
            .border(1.dp, afterColor.copy(alpha = 0.7f), CutCornerShape(3.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Стаб: ${delta.beforePercent}%→${delta.afterPercent}% ($deltaSign)$riskTag",
            color = afterColor,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
