package com.example.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.*
import com.example.ui.theme.*
import kotlin.math.abs

private fun branchLinkColor(category: MutationCategory?): Color = when (category) {
    MutationCategory.CHTHONIC_FLESH -> ToxicGreen
    MutationCategory.IRON_CYBERNETICS -> ForgeAmber
    MutationCategory.OCCULT_SIGIL -> EldritchViolet
    null -> SanityCyan
}

private fun quadraticPoint(p0: Offset, p1: Offset, p2: Offset, t: Float): Offset {
    val u = 1f - t
    val tt = t * t
    val uu = u * u
    return Offset(
        x = uu * p0.x + 2f * u * t * p1.x + tt * p2.x,
        y = uu * p0.y + 2f * u * t * p1.y + tt * p2.y
    )
}

@Composable
fun SynergyConduitRail(
    report: SynergyGraphReport,
    focusTarget: EvolutionFocusTarget,
    slotAnchorXFractions: Map<MutationSlot, Float>,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "synergy_conduit_anim")
    val flowPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "synergy_flow_phase"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "synergy_glow_pulse"
    )

    val hasAnyFocus = focusTarget !is EvolutionFocusTarget.None
    val railHeight = if (report.links.isNotEmpty() || hasAnyFocus) 38.dp else 18.dp

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(railHeight)
            .testTag("synergy_conduit_canvas")
    ) {
        val w = size.width
        val h = size.height
        val slotList = MutationSlot.entries

        fun slotX(slot: MutationSlot): Float {
            val measured = slotAnchorXFractions[slot]
            if (measured != null && measured in 0.01f..0.99f) {
                return w * measured
            }
            val idx = slotList.indexOf(slot).coerceAtLeast(0)
            return w * ((idx + 0.5f) / slotList.size.toFloat())
        }

        // Subtle baseline circuit rail trace across the 5 slot pins
        val baseY = h - 4f
        drawLine(
            color = BorderMetal.copy(alpha = 0.45f),
            start = Offset(slotX(MutationSlot.HEAD), baseY),
            end = Offset(slotX(MutationSlot.CORE), baseY),
            strokeWidth = 1.5f
        )

        // Pin sockets for each of the 5 anatomical slots
        slotList.forEach { slot ->
            val sx = slotX(slot)
            val isHighlighted = slot in report.highlightedSlots
            val isConflict = slot in report.conflictingSlots
            val pinColor = when {
                isConflict -> BloodCrimson
                isHighlighted -> SanityCyan
                else -> BorderMetal.copy(alpha = 0.7f)
            }
            drawLine(
                color = pinColor,
                start = Offset(sx, h),
                end = Offset(sx, baseY - 3f),
                strokeWidth = if (isHighlighted || isConflict) 2.5f else 1.5f
            )
            drawCircle(
                color = pinColor,
                radius = if (isHighlighted || isConflict) 3.6f else 2.4f,
                center = Offset(sx, baseY - 3f)
            )
        }

        // Draw non-focused baseline links first, then focused/preview/warning links on top
        val orderedLinks = report.links.sortedBy {
            when {
                it.kind == SynergyLinkKind.CONFLICT_WARNING -> 3
                it.isFocused || it.state == SynergyLinkState.PREVIEW -> 2
                else -> 1
            }
        }

        orderedLinks.forEachIndexed { idx, link ->
            val x1 = slotX(link.fromSlot)
            val x2 = slotX(link.toSlot)
            val spanSlots = abs(slotList.indexOf(link.fromSlot) - slotList.indexOf(link.toSlot)).coerceAtLeast(1)
            val archHeight = ((h - 10f) * (0.34f + 0.16f * spanSlots)).coerceAtMost(h - 7f)
            val p0 = Offset(x1, baseY - 3f)
            val p2 = Offset(x2, baseY - 3f)
            val p1 = Offset((x1 + x2) * 0.5f, (baseY - 3f - archHeight).coerceAtLeast(3f))

            val path = Path().apply {
                moveTo(p0.x, p0.y)
                quadraticTo(p1.x, p1.y, p2.x, p2.y)
            }

            val isEmphasized = !hasAnyFocus || link.isFocused || link.state != SynergyLinkState.ACTIVE
            val intensityAlpha = if (isEmphasized) 1f else 0.24f

            when (link.kind) {
                SynergyLinkKind.BRANCH_RESONANCE -> {
                    val col = branchLinkColor(link.category)
                    val isPreview = link.state == SynergyLinkState.PREVIEW
                    val mainAlpha = (if (link.isFocused || isPreview) 0.85f + 0.15f * glowPulse else 0.55f) * intensityAlpha

                    // Outer glow rail
                    drawPath(
                        path = path,
                        color = col.copy(alpha = (if (link.isFocused || isPreview) 0.26f else 0.12f) * intensityAlpha),
                        style = Stroke(width = if (link.isFocused || isPreview) 8f else 5f, cap = StrokeCap.Round)
                    )
                    // Core conduit line
                    drawPath(
                        path = path,
                        color = col.copy(alpha = mainAlpha),
                        style = Stroke(
                            width = if (link.isFocused || isPreview) 2.6f else 1.8f,
                            cap = StrokeCap.Round,
                            pathEffect = if (isPreview) PathEffect.dashPathEffect(floatArrayOf(12f, 5f), -flowPhase * 34f) else null
                        )
                    )
                    // Animated energy pulse bead traveling along arc
                    if (isEmphasized) {
                        val t = (flowPhase + idx * 0.23f) % 1f
                        val bead = quadraticPoint(p0, p1, p2, t)
                        drawCircle(
                            color = BoneIvory.copy(alpha = 0.9f * intensityAlpha),
                            radius = if (link.isFocused || isPreview) 3.2f else 2.2f,
                            center = bead
                        )
                    }
                }

                SynergyLinkKind.TRAIT_COMBO -> {
                    val isPreview = link.state == SynergyLinkState.PREVIEW
                    val alphaMul = if (link.isFocused || isPreview) 0.95f else 0.72f * intensityAlpha

                    // Cyan aura + ForgeAmber core rail for dual-trait synergy
                    drawPath(
                        path = path,
                        color = SanityCyan.copy(alpha = 0.30f * alphaMul),
                        style = Stroke(width = 8.5f, cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = path,
                        color = SanityCyan.copy(alpha = 0.9f * alphaMul),
                        style = Stroke(width = 3.0f, cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = path,
                        color = ForgeAmber.copy(alpha = 0.9f * alphaMul),
                        style = Stroke(
                            width = 1.6f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 5f), -flowPhase * 28f)
                        )
                    )
                    // Diamond combo node at arc midpoint
                    val mid = quadraticPoint(p0, p1, p2, 0.5f)
                    val r = if (link.isFocused || isPreview) 4.6f else 3.6f
                    val diamond = Path().apply {
                        moveTo(mid.x, mid.y - r)
                        lineTo(mid.x + r, mid.y)
                        lineTo(mid.x, mid.y + r)
                        lineTo(mid.x - r, mid.y)
                        close()
                    }
                    drawPath(path = diamond, color = ForgeAmber.copy(alpha = alphaMul))
                    drawPath(
                        path = diamond,
                        color = BoneIvory.copy(alpha = alphaMul),
                        style = Stroke(width = 1f)
                    )
                }

                SynergyLinkKind.CONFLICT_WARNING -> {
                    val warnAlpha = (0.65f + 0.35f * glowPulse) * intensityAlpha
                    drawPath(
                        path = path,
                        color = BloodCrimson.copy(alpha = 0.24f * warnAlpha),
                        style = Stroke(width = 7f, cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = path,
                        color = BloodCrimson.copy(alpha = warnAlpha),
                        style = Stroke(
                            width = 2.4f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), flowPhase * 26f)
                        )
                    )
                    // Conflict X spark at arc apex
                    val mid = quadraticPoint(p0, p1, p2, 0.5f)
                    val s = 3.5f
                    drawLine(SlagEmber.copy(alpha = warnAlpha), Offset(mid.x - s, mid.y - s), Offset(mid.x + s, mid.y + s), 2f)
                    drawLine(SlagEmber.copy(alpha = warnAlpha), Offset(mid.x - s, mid.y + s), Offset(mid.x + s, mid.y - s), 2f)
                }
            }
        }
    }
}

@Composable
fun SynergyTelemetryBar(
    report: SynergyGraphReport,
    focusTarget: EvolutionFocusTarget,
    onClearFocus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasFocus = focusTarget !is EvolutionFocusTarget.None
    val hasContent = report.focusSummary != null ||
        report.activeComboTitles.isNotEmpty() ||
        report.previewComboTitles.isNotEmpty() ||
        report.conflictAlerts.isNotEmpty()

    AnimatedVisibility(visible = hasContent) {
        val borderColor = when {
            report.conflictAlerts.isNotEmpty() && report.previewComboTitles.isEmpty() -> BloodCrimson.copy(alpha = 0.85f)
            report.previewComboTitles.isNotEmpty() || report.activeComboTitles.isNotEmpty() -> SanityCyan.copy(alpha = 0.85f)
            hasFocus -> EldritchViolet.copy(alpha = 0.85f)
            else -> BorderMetal
        }

        Column(
            modifier = modifier
                .fillMaxWidth()
                .testTag("synergy_telemetry_bar")
                .clip(CutCornerShape(4.dp))
                .background(AbyssalDark.copy(alpha = 0.94f))
                .border(1.dp, borderColor, CutCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = report.focusSummary ?: "🔗 МЕРЕЖА СИНЕРГІЙ АКТИВНА",
                    color = if (hasFocus) BoneIvory else SanityCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (hasFocus) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .testTag("btn_clear_synergy_focus")
                            .clip(CutCornerShape(2.dp))
                            .background(SurfaceVariantIron)
                            .border(1.dp, BorderMetal, CutCornerShape(2.dp))
                            .clickable { onClearFocus() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "СКИНУТИ",
                            color = AshGrey,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // Combo chips & conflict alerts
            val allCombos = (report.previewComboTitles + report.activeComboTitles).distinct()
            if (allCombos.isNotEmpty() || report.conflictAlerts.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    allCombos.take(2).forEach { title ->
                        val isPreview = title in report.previewComboTitles
                        Box(
                            modifier = Modifier
                                .background(
                                    (if (isPreview) ForgeAmber else SanityCyan).copy(alpha = 0.16f),
                                    CutCornerShape(2.dp)
                                )
                                .border(
                                    1.dp,
                                    if (isPreview) ForgeAmber else SanityCyan,
                                    CutCornerShape(2.dp)
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "⚡ $title",
                                color = if (isPreview) ForgeAmber else SanityCyan,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1
                            )
                        }
                    }

                    report.conflictAlerts.firstOrNull()?.let { warn ->
                        Box(
                            modifier = Modifier
                                .testTag("synergy_conflict_chip")
                                .background(BloodCrimson.copy(alpha = 0.2f), CutCornerShape(2.dp))
                                .border(1.dp, BloodCrimson, CutCornerShape(2.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "⚠ $warn",
                                color = SlagEmber,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
