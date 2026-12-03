package com.example.ui.screen

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.OverheatFractureCatalog
import com.example.model.EvolutionSin
import com.example.model.Mutation
import com.example.model.MutationCategory
import com.example.model.MutationSlot
import com.example.model.SlotIntegrationPulseFx
import com.example.model.SlotStabilityReport
import com.example.model.StabilityTier
import com.example.ui.theme.*
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun AnimatedAnatomicalSlotCard(
    slot: MutationSlot,
    activeMutation: Mutation?,
    isInspected: Boolean,
    pulseFx: SlotIntegrationPulseFx?,
    stabilityReport: SlotStabilityReport? = null,
    isSynergyHighlighted: Boolean = false,
    isSynergyConflict: Boolean = false,
    isOverheated: Boolean = false,
    overheatSeverity: Float = 0f,
    engravedSin: EvolutionSin? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeCategory = if (pulseFx?.slot == slot) pulseFx.category else activeMutation?.category
    val (branchPrimary, branchAccent) = when (activeCategory) {
        MutationCategory.CHTHONIC_FLESH -> ToxicGreen to BloodCrimson
        MutationCategory.IRON_CYBERNETICS -> ForgeAmber to SanityCyan
        MutationCategory.OCCULT_SIGIL -> EldritchViolet to BloodCrimson
        null -> BorderMetal to BorderMetal
    }

    // Soft continuous breathing phase for occupied slots
    val infiniteTransition = rememberInfiniteTransition(label = "slot_breath_${slot.name}")
    val breath by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath_alpha_${slot.name}"
    )

    // One-shot surge animation triggered whenever this slot integrates/upgrades an organ
    val surgeProgress = remember { Animatable(0f) }
    val activePulseId = if (pulseFx?.slot == slot) pulseFx.id else 0L
    LaunchedEffect(activePulseId) {
        if (activePulseId != 0L && pulseFx != null) {
            surgeProgress.snapTo(0.01f)
            surgeProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = pulseFx.durationMs.toInt().coerceAtLeast(350),
                    easing = LinearOutSlowInEasing
                )
            )
            surgeProgress.snapTo(0f)
        }
    }

    val slotTier = stabilityReport?.tier ?: StabilityTier.OPTIMAL
    val isSlotCritical = activeMutation != null &&
        (slotTier == StabilityTier.UNSTABLE || slotTier == StabilityTier.COLLAPSE)
    val slotStabilityColor = stabilityTierColor(slotTier)

    // Progressive slot fracture intensity & micro-jitter while organism is overheated (< 20%)
    val slotStrainedInOverheat = isOverheated && (activeMutation != null || isSlotCritical)
    val slotFractureLevel by animateFloatAsState(
        targetValue = if (slotStrainedInOverheat) overheatSeverity.coerceAtLeast(0.25f) else 0f,
        animationSpec = tween(
            durationMillis = if (isOverheated) 240 else 480,
            easing = FastOutSlowInEasing
        ),
        label = "slot_fracture_${slot.name}"
    )
    val jitterPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 190, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "slot_jitter_${slot.name}"
    )

    val isBursting = surgeProgress.value > 0.005f && surgeProgress.value < 0.995f
    val borderColor = when {
        isBursting -> Color.White.copy(alpha = 0.85f)
        isSynergyConflict -> BloodCrimson.copy(alpha = 0.65f + 0.35f * breath)
        isInspected -> BoneIvory
        isSynergyHighlighted -> SanityCyan.copy(alpha = 0.72f + 0.28f * breath)
        isSlotCritical -> slotStabilityColor.copy(alpha = 0.55f + 0.45f * breath)
        activeMutation != null -> branchPrimary.copy(alpha = 0.55f + 0.45f * breath)
        else -> BorderMetal
    }

    Box(
        modifier = modifier
            .heightIn(min = 66.dp)
            .graphicsLayer {
                if (slotStrainedInOverheat && overheatSeverity > 0.05f) {
                    val shiftPx = 1.35.dp.toPx() * overheatSeverity.coerceIn(0.25f, 1f)
                    val offset = slot.ordinal * 1.15f
                    translationX = sin(jitterPhase + offset) * shiftPx
                    translationY = cos(jitterPhase * 1.3f + offset) * (shiftPx * 0.6f)
                }
            }
            .testTag("slot_${slot.name.lowercase()}")
            .clip(CutCornerShape(4.dp))
            .background(if (activeMutation != null) SurfaceVariantIron else AbyssalDark)
            .border(
                width = if (isBursting || isInspected || isSlotCritical || isSynergyHighlighted || isSynergyConflict) 2.dp else 1.2.dp,
                color = borderColor,
                shape = CutCornerShape(4.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        // 16-Bit Procedural Branch Motif + Breathing Glow + Surge Sparks
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f

            if (isSynergyHighlighted) {
                drawRect(
                    color = SanityCyan.copy(alpha = 0.10f + 0.08f * breath),
                    size = size
                )
            } else if (isSynergyConflict) {
                drawRect(
                    color = BloodCrimson.copy(alpha = 0.10f + 0.08f * breath),
                    size = size
                )
            }

            if (activeMutation != null && activeCategory != null) {
                // Soft background breath wash
                drawRect(
                    color = branchPrimary.copy(alpha = 0.07f + 0.11f * breath),
                    size = size
                )

                // Branch-distinct internal motif
                when (activeCategory) {
                    MutationCategory.CHTHONIC_FLESH -> {
                        val veinAlpha = 0.25f + 0.25f * breath
                        // Organic branching tendrils from opposite corners
                        drawLine(
                            color = branchPrimary.copy(alpha = veinAlpha),
                            start = Offset(2f, h - 2f),
                            end = Offset(cx - 4f, cy + 2f),
                            strokeWidth = 1.6f
                        )
                        drawLine(
                            color = branchPrimary.copy(alpha = veinAlpha),
                            start = Offset(cx - 4f, cy + 2f),
                            end = Offset(w * 0.35f, h * 0.22f),
                            strokeWidth = 1.2f
                        )
                        drawLine(
                            color = branchAccent.copy(alpha = veinAlpha),
                            start = Offset(w - 2f, 2f),
                            end = Offset(cx + 5f, cy - 3f),
                            strokeWidth = 1.5f
                        )
                        // Pulsing spore nodes
                        drawCircle(
                            color = branchPrimary.copy(alpha = 0.45f * breath),
                            radius = 2.2f + breath,
                            center = Offset(w * 0.22f, h * 0.72f)
                        )
                        drawCircle(
                            color = branchAccent.copy(alpha = 0.45f * breath),
                            radius = 2f + breath * 0.8f,
                            center = Offset(w * 0.78f, h * 0.24f)
                        )
                    }
                    MutationCategory.IRON_CYBERNETICS -> {
                        val metalAlpha = 0.32f + 0.28f * breath
                        // Corner rivets
                        val rOff = 5f
                        drawRect(branchPrimary.copy(alpha = metalAlpha), Offset(rOff, rOff), Size(2.5f, 2.5f))
                        drawRect(branchPrimary.copy(alpha = metalAlpha), Offset(w - rOff - 2.5f, rOff), Size(2.5f, 2.5f))
                        drawRect(branchPrimary.copy(alpha = metalAlpha), Offset(rOff, h - rOff - 2.5f), Size(2.5f, 2.5f))
                        drawRect(branchPrimary.copy(alpha = metalAlpha), Offset(w - rOff - 2.5f, h - rOff - 2.5f), Size(2.5f, 2.5f))
                        // Mechanical corner brackets & gear ticks
                        drawLine(branchAccent.copy(alpha = metalAlpha * 0.75f), Offset(0f, cy), Offset(4f, cy), 1.5f)
                        drawLine(branchAccent.copy(alpha = metalAlpha * 0.75f), Offset(w - 4f, cy), Offset(w, cy), 1.5f)
                        drawLine(branchPrimary.copy(alpha = metalAlpha * 0.65f), Offset(cx - 8f, 3f), Offset(cx + 8f, 3f), 1.5f)
                    }
                    MutationCategory.OCCULT_SIGIL -> {
                        val sigilAlpha = 0.28f + 0.32f * breath
                        val rad = min(w, h) * 0.34f
                        drawCircle(
                            color = branchPrimary.copy(alpha = sigilAlpha),
                            radius = rad,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.2f)
                        )
                        val diamond = Path().apply {
                            moveTo(cx, cy - rad * 1.15f)
                            lineTo(cx + rad * 1.15f, cy)
                            lineTo(cx, cy + rad * 1.15f)
                            lineTo(cx - rad * 1.15f, cy)
                            close()
                        }
                        drawPath(
                            path = diamond,
                            color = branchAccent.copy(alpha = sigilAlpha * 0.85f),
                            style = Stroke(width = 1f)
                        )
                    }
                }
            }

            if (engravedSin != null) {
                drawSinTattooRune(
                    sinType = engravedSin.type,
                    auraColor = EldritchViolet,
                    coreColor = BloodCrimson,
                    alpha = 0.65f + 0.35f * breath
                )
            }

            // Integration Surge Burst FX
            if (isBursting) {
                val p = surgeProgress.value
                val fade = (1f - p).coerceIn(0f, 1f)
                val isUpgrade = pulseFx?.slot == slot && pulseFx.isUpgrade

                // Initial core flash
                if (p < 0.32f) {
                    val flashAlpha = ((0.32f - p) / 0.32f) * 0.55f
                    drawRect(
                        color = Color.White.copy(alpha = flashAlpha),
                        size = size
                    )
                }

                // Expanding shockwave rectangle
                val inset = (1f - p) * min(w, h) * 0.28f
                drawRect(
                    color = branchPrimary.copy(alpha = fade * 0.95f),
                    topLeft = Offset(inset, inset),
                    size = Size((w - inset * 2f).coerceAtLeast(2f), (h - inset * 2f).coerceAtLeast(2f)),
                    style = Stroke(width = if (isUpgrade) 3.5f else 2.5f)
                )

                if (isUpgrade) {
                    drawRect(
                        color = SanityCyan.copy(alpha = fade * 0.8f),
                        topLeft = Offset(inset * 0.5f, inset * 0.5f),
                        size = Size((w - inset).coerceAtLeast(2f), (h - inset).coerceAtLeast(2f)),
                        style = Stroke(width = 1.8f)
                    )
                }

                // 8 Pixel sparks flying radially in branch color
                val maxSparkDist = min(w, h) * 0.62f
                for (i in 0 until 8) {
                    val angle = i * (PI.toFloat() / 4f) + (p * 0.4f)
                    val dist = maxSparkDist * (0.25f + p * 0.85f)
                    val sx = cx + cos(angle) * dist
                    val sy = cy + sin(angle) * dist
                    val sparkColor = when {
                        i % 3 == 0 -> Color.White
                        i % 2 == 0 -> branchPrimary
                        else -> branchAccent
                    }
                    drawRect(
                        color = sparkColor.copy(alpha = fade),
                        topLeft = Offset(sx - 2f, sy - 2f),
                        size = Size(4f, 4f)
                    )
                }
            }

            // Overheat per-slot glowing ember fissures (progressively denser 19% -> 0%, smooth heal on >= 20%)
            if (slotFractureLevel > 0.01f) {
                val reach = OverheatFractureCatalog.crackReachFraction(slotFractureLevel)
                val crackAlpha = (slotFractureLevel * 1.1f).coerceIn(0f, 1f) * (0.72f + 0.28f * breath)
                val isHealing = !isOverheated
                OverheatFractureCatalog.slotFractureBranches(slot)
                    .filter { slotFractureLevel >= it.minSeverity }
                    .forEach { branch ->
                        val clipped = OverheatFractureCatalog.clippedPolyline(branch.points, reach)
                        if (clipped.size >= 2) {
                            val crackPath = Path().apply {
                                moveTo(clipped[0].first * w, clipped[0].second * h)
                                for (i in 1 until clipped.size) {
                                    lineTo(clipped[i].first * w, clipped[i].second * h)
                                }
                            }
                            drawPath(
                                path = crackPath,
                                color = (if (isHealing) SanityCyan else BloodCrimson).copy(alpha = 0.40f * crackAlpha),
                                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Miter)
                            )
                            drawPath(
                                path = crackPath,
                                color = (if (isHealing) ToxicGreen else SlagEmber).copy(alpha = 0.88f * crackAlpha),
                                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
                            )
                            drawPath(
                                path = crackPath,
                                color = (if (isHealing) BoneIvory else ForgeAmber).copy(alpha = 0.85f * crackAlpha),
                                style = Stroke(width = 0.7.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
                            )
                        }
                    }
            }
        }

        Column(
            modifier = Modifier.padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (engravedSin != null) "⛧ ${slotLabelShort(slot)}" else slotLabelShort(slot),
                color = when {
                    engravedSin != null -> BloodCrimson
                    activeMutation != null -> BoneIvory.copy(alpha = 0.75f)
                    else -> AshGrey
                },
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = activeMutation?.name?.take(7) ?: "Вільно",
                color = if (activeMutation != null) BoneIvory else Color.DarkGray,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            if (activeMutation != null) {
                Text(
                    text = "Ранг ${activeMutation.tierRoman()}",
                    color = if (isBursting) Color.White else branchPrimary,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            if (stabilityReport != null) {
                Spacer(modifier = Modifier.height(3.dp))
                val filledSegs = if (activeMutation == null) {
                    4
                } else {
                    ceil((stabilityReport.stabilityPercent / 25.0)).toInt().coerceIn(0, 4)
                }
                val barColor = if (activeMutation == null) BorderMetal.copy(alpha = 0.6f) else slotStabilityColor
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp)
                        .testTag("slot_stability_bar_${slot.name.lowercase()}"),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (seg in 1..4) {
                        val lit = seg <= filledSegs
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .background(
                                    if (lit) barColor else VoidBlack,
                                    CutCornerShape(1.dp)
                                )
                                .border(
                                    0.5.dp,
                                    if (lit) barColor else BorderMetal.copy(alpha = 0.4f),
                                    CutCornerShape(1.dp)
                                )
                        )
                    }
                }
            }
        }
    }
}

private fun slotLabelShort(slot: MutationSlot): String = when (slot) {
    MutationSlot.HEAD -> "ГОЛОВА"
    MutationSlot.ARMS -> "РУКИ"
    MutationSlot.TORSO -> "ТОРС"
    MutationSlot.LEGS -> "НОГИ"
    MutationSlot.CORE -> "ЯДРО"
}
