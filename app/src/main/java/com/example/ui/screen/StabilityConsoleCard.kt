package com.example.ui.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.EvolutionEngine
import com.example.engine.OverheatFractureCatalog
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

@Composable
fun OverheatAlertBanner(
    overallPercent: Int,
    canStabilize: Boolean,
    modifier: Modifier = Modifier
) {
    val pulseTransition = rememberInfiniteTransition(label = "overheat_banner_pulse")
    val flicker by pulseTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "overheat_banner_alpha"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("overheat_alert_banner")
            .clip(CutCornerShape(4.dp))
            .background(BloodCrimson.copy(alpha = 0.22f * flicker))
            .border(1.5.dp, BloodCrimson.copy(alpha = flicker), CutCornerShape(4.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "☣️ ПЕРЕГРІВ СИМБІОЗУ (${overallPercent}%)",
                color = BoneIvory,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = if (canStabilize) {
                    "Критичне відторгнення! Натисніть СТАБІЛІЗУВАТИ або вилучіть слот."
                } else {
                    "Критичне відторгнення! Вилучіть перевантажений слот або поповніть ресурси."
                },
                color = ForgeAmber,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Text(
            text = "КРИТ.",
            color = BloodCrimson,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun OverheatScreenOverlay(
    isOverheated: Boolean,
    coolingPulseProgress: Float,
    modifier: Modifier = Modifier,
    overallPercent: Int = if (isOverheated) 10 else 100
) {
    val overheatAlpha by animateFloatAsState(
        targetValue = if (isOverheated) 1f else 0f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "overheat_overlay_fade"
    )
    val targetSeverity = if (isOverheated) {
        EvolutionEngine.overheatSeverityForStability(overallPercent).coerceAtLeast(0.24f)
    } else {
        0f
    }
    val animatedSeverity by animateFloatAsState(
        targetValue = targetSeverity,
        animationSpec = tween(
            durationMillis = if (isOverheated) 280 else 520,
            easing = FastOutSlowInEasing
        ),
        label = "overheat_fracture_severity"
    )
    val isCooling = coolingPulseProgress > 0.01f && coolingPulseProgress < 0.99f
    if (overheatAlpha <= 0.005f && animatedSeverity <= 0.005f && !isCooling) return

    val transition = rememberInfiniteTransition(label = "overheat_screen_fx")
    val vignetteBreath by transition.animateFloat(
        initialValue = 0.48f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vignette_breath"
    )
    val scanlineFlicker by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 150, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scanline_flicker"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("overheat_screen_overlay")
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        if (overheatAlpha > 0.005f) {
            val strength = overheatAlpha * vignetteBreath
            val maxDim = maxOf(w, h)

            // 1. Pulsing radial crimson vignette around edges while keeping center legible
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to Color.Transparent,
                    0.55f to BloodCrimson.copy(alpha = 0.05f * strength),
                    0.85f to BloodCrimson.copy(alpha = 0.24f * strength),
                    1.0f to BloodCrimson.copy(alpha = 0.44f * strength),
                    center = Offset(w / 2f, h / 2f),
                    radius = maxDim * 0.72f
                ),
                size = size
            )

            // 2. Subtle 16-bit crimson scanline flicker
            val stepPx = 6.dp.toPx().coerceAtLeast(8f)
            val lineAlpha = 0.045f * overheatAlpha * scanlineFlicker
            var yPos = 0f
            while (yPos < h) {
                drawLine(
                    color = BloodCrimson.copy(alpha = lineAlpha),
                    start = Offset(0f, yPos),
                    end = Offset(w, yPos),
                    strokeWidth = 1.5f
                )
                yPos += stepPx
            }

            // 3. Flickering perimeter hazard frame + corner brackets
            val borderStroke = 3.dp.toPx()
            drawRect(
                color = BloodCrimson.copy(alpha = 0.78f * strength),
                topLeft = Offset(borderStroke / 2f, borderStroke / 2f),
                size = Size(w - borderStroke, h - borderStroke),
                style = Stroke(width = borderStroke)
            )
            drawRect(
                color = SlagEmber.copy(alpha = 0.35f * overheatAlpha * scanlineFlicker),
                topLeft = Offset(borderStroke * 2f, borderStroke * 2f),
                size = Size((w - borderStroke * 4f).coerceAtLeast(1f), (h - borderStroke * 4f).coerceAtLeast(1f)),
                style = Stroke(width = 1.5f)
            )
        }

        // 4. Progressive perimeter & corner glowing fractures (grow 19% -> 0%, retract cleanly on healing)
        if (animatedSeverity > 0.01f) {
            val activeBranches = OverheatFractureCatalog.activeScreenBranches(animatedSeverity)
            val reach = OverheatFractureCatalog.crackReachFraction(animatedSeverity)
            val crackPulse = 0.72f + 0.28f * scanlineFlicker
            val crackAlpha = (animatedSeverity * 1.15f).coerceIn(0f, 1f) * crackPulse
            val isHealing = !isOverheated

            activeBranches.forEach { branch ->
                val clipped = OverheatFractureCatalog.clippedPolyline(branch.points, reach)
                if (clipped.size >= 2) {
                    val path = Path().apply {
                        moveTo(clipped[0].first * w, clipped[0].second * h)
                        for (i in 1 until clipped.size) {
                            lineTo(clipped[i].first * w, clipped[i].second * h)
                        }
                    }
                    // Outer heat aura
                    drawPath(
                        path = path,
                        color = (if (isHealing) SanityCyan else BloodCrimson).copy(alpha = 0.34f * crackAlpha),
                        style = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Miter)
                    )
                    // Molten mid fissure
                    drawPath(
                        path = path,
                        color = (if (isHealing) ToxicGreen else SlagEmber).copy(alpha = 0.85f * crackAlpha),
                        style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
                    )
                    // Hot core line
                    drawPath(
                        path = path,
                        color = (if (isHealing) BoneIvory else ForgeAmber).copy(alpha = (0.55f + 0.40f * animatedSeverity) * crackAlpha),
                        style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
                    )
                    // Glowing ember sparks at inner fracture vertices under severe overload
                    if (!isHealing && animatedSeverity >= 0.50f && clipped.size >= 3) {
                        val tip = clipped.last()
                        drawCircle(
                            color = ForgeAmber.copy(alpha = 0.85f * crackAlpha),
                            radius = 2.2.dp.toPx(),
                            center = Offset(tip.first * w, tip.second * h)
                        )
                    }
                }
            }
        }

        // 5. Cool cyan/emerald recovery discharge flash when stabilized >= 20%
        if (isCooling) {
            val fade = (1f - coolingPulseProgress).coerceIn(0f, 1f)
            val maxDim = maxOf(w, h)
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to Color.Transparent,
                    0.52f to SanityCyan.copy(alpha = 0.08f * fade),
                    1.0f to ToxicGreen.copy(alpha = 0.34f * fade),
                    center = Offset(w / 2f, h / 2f),
                    radius = maxDim * (0.55f + coolingPulseProgress * 0.35f)
                ),
                size = size
            )
            val coolStroke = (4.dp.toPx() * fade).coerceAtLeast(1f)
            drawRect(
                color = SanityCyan.copy(alpha = 0.85f * fade),
                topLeft = Offset(coolStroke / 2f, coolStroke / 2f),
                size = Size(w - coolStroke, h - coolStroke),
                style = Stroke(width = coolStroke)
            )
        }
    }
}
