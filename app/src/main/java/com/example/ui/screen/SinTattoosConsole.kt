package com.example.ui.screen

import androidx.compose.animation.core.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.EvolutionEngine
import com.example.model.EvolutionSinType
import com.example.model.Player
import com.example.ui.components.PixelCard
import com.example.ui.components.RetroButton
import com.example.ui.theme.*
import kotlin.math.min

fun DrawScope.drawSinTattooRune(
    sinType: EvolutionSinType,
    auraColor: Color,
    coreColor: Color,
    alpha: Float = 0.85f
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val r = min(w, h) * 0.34f

    val path = Path().apply {
        when (sinType) {
            EvolutionSinType.AVARICE -> {
                // Inverted ritual triangle + central eye slit
                moveTo(cx - r, cy - r * 0.72f)
                lineTo(cx + r, cy - r * 0.72f)
                lineTo(cx, cy + r * 0.95f)
                close()
                moveTo(cx - r * 0.45f, cy - r * 0.15f)
                lineTo(cx, cy - r * 0.42f)
                lineTo(cx + r * 0.45f, cy - r * 0.15f)
                lineTo(cx, cy + r * 0.12f)
                close()
            }
            EvolutionSinType.WRATH -> {
                // Crossed jagged blades + vertical spine rune
                moveTo(cx - r * 0.8f, cy - r * 0.8f)
                lineTo(cx + r * 0.8f, cy + r * 0.8f)
                moveTo(cx + r * 0.8f, cy - r * 0.8f)
                lineTo(cx - r * 0.8f, cy + r * 0.8f)
                moveTo(cx, cy - r)
                lineTo(cx, cy + r)
            }
            EvolutionSinType.GLUTTONY -> {
                // Diamond maw + opposing fang chevrons
                moveTo(cx, cy - r)
                lineTo(cx + r * 0.85f, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r * 0.85f, cy)
                close()
                moveTo(cx - r * 0.42f, cy - r * 0.25f)
                lineTo(cx, cy + r * 0.08f)
                lineTo(cx + r * 0.42f, cy - r * 0.25f)
            }
            EvolutionSinType.PRIDE -> {
                // Shattered diamond halo + vertical fracture bolt
                moveTo(cx - r * 0.85f, cy - r * 0.2f)
                lineTo(cx - r * 0.3f, cy - r * 0.85f)
                lineTo(cx + r * 0.3f, cy - r * 0.85f)
                lineTo(cx + r * 0.85f, cy - r * 0.2f)
                moveTo(cx - r * 0.75f, cy + r * 0.35f)
                lineTo(cx, cy + r * 0.92f)
                lineTo(cx + r * 0.75f, cy + r * 0.35f)
                moveTo(cx, cy - r)
                lineTo(cx - r * 0.15f, cy)
                lineTo(cx + r * 0.15f, cy + r * 0.25f)
                lineTo(cx, cy + r)
            }
            EvolutionSinType.DECAY -> {
                // Occult octagon fracture + inner void cross
                moveTo(cx - r * 0.5f, cy - r * 0.9f)
                lineTo(cx + r * 0.5f, cy - r * 0.9f)
                lineTo(cx + r * 0.9f, cy - r * 0.4f)
                lineTo(cx + r * 0.9f, cy + r * 0.4f)
                lineTo(cx + r * 0.5f, cy + r * 0.9f)
                lineTo(cx - r * 0.5f, cy + r * 0.9f)
                lineTo(cx - r * 0.9f, cy + r * 0.4f)
                lineTo(cx - r * 0.9f, cy - r * 0.4f)
                close()
                moveTo(cx - r * 0.45f, cy)
                lineTo(cx + r * 0.45f, cy)
                moveTo(cx, cy - r * 0.45f)
                lineTo(cx, cy + r * 0.45f)
            }
        }
    }

    drawPath(
        path = path,
        color = auraColor.copy(alpha = 0.38f * alpha),
        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Miter)
    )
    drawPath(
        path = path,
        color = coreColor.copy(alpha = 0.92f * alpha),
        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
    )
}

@Composable
fun SinTattoosConsoleCard(
    player: Player,
    onPurifySin: (EvolutionSinType) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "sin_tattoos_pulse")
    val runePulse by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sin_rune_alpha"
    )

    val hasSins = player.activeSins.isNotEmpty()
    val isPressured = player.overheatPressure > 0 || EvolutionEngine.isOverheated(player)
    val cardBorderColor = when {
        hasSins -> BloodCrimson.copy(alpha = 0.65f + 0.30f * runePulse)
        isPressured -> EldritchViolet.copy(alpha = 0.78f)
        else -> BorderMetal
    }

    PixelCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sin_tattoos_console"),
        borderColor = cardBorderColor,
        backgroundColor = AbyssalDark
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "⛧ ТАТУЮВАННЯ ГРІХІВ (${player.activeSins.size}/5)",
                color = if (hasSins) BloodCrimson else EldritchViolet,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "✦ ${player.essence}",
                    color = SanityCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("sin_essence_count")
                )
                Text(
                    text = "ТИСК: ${player.overheatPressure}%",
                    color = if (player.overheatPressure >= 65) BloodCrimson else if (player.overheatPressure > 0) SlagEmber else AshGrey,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("sin_overheat_pressure")
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Overheat Pressure Meter (0..100% until next Sin Tattoo)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val totalSegs = 10
            val litSegs = (player.overheatPressure / 10).coerceIn(0, totalSegs)
            for (seg in 1..totalSegs) {
                val lit = seg <= litSegs
                val segColor = when {
                    seg >= 8 -> BloodCrimson
                    seg >= 5 -> SlagEmber
                    else -> EldritchViolet
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .background(if (lit) segColor else VoidBlack, CutCornerShape(1.dp))
                        .border(0.8.dp, if (lit) segColor else BorderMetal.copy(alpha = 0.5f), CutCornerShape(1.dp))
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (player.activeSins.isEmpty()) {
            Text(
                text = if (EvolutionEngine.isOverheated(player)) {
                    "⚠️ У стані перегріву (<20%) тиск накопичує прокляте татуювання при ходах та мутаціях."
                } else {
                    "Чиста шкіра • Тривале перебування нижче 20% стабільності залишає татуювання-дебафи."
                },
                color = if (EvolutionEngine.isOverheated(player)) SlagEmber else AshGrey,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        } else {
            val canAffordPurify = EvolutionEngine.canAffordPurifySin(player)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                player.activeSins.forEach { sin ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sin_tattoo_card_${sin.type.name.lowercase()}")
                            .clip(CutCornerShape(3.dp))
                            .background(SurfaceVariantIron.copy(alpha = 0.85f))
                            .border(1.dp, EldritchViolet.copy(alpha = 0.7f), CutCornerShape(3.dp))
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(VoidBlack, CutCornerShape(3.dp))
                                .border(1.dp, BloodCrimson.copy(alpha = 0.75f), CutCornerShape(3.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawSinTattooRune(
                                    sinType = sin.type,
                                    auraColor = EldritchViolet,
                                    coreColor = BloodCrimson,
                                    alpha = 0.75f + 0.25f * runePulse
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${sin.type.title} [${sin.type.boundSlot.title.substringBefore(" /")}]",
                                color = BoneIvory,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${sin.type.debuffSummary} • Руна: ${sin.type.runeTitle}",
                                color = SlagEmber,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        RetroButton(
                            text = "🕯️ ${EvolutionEngine.SIN_PURIFY_ESSENCE_COST}Е/${EvolutionEngine.SIN_PURIFY_BIOMASS_COST}Б/${EvolutionEngine.SIN_PURIFY_SCRAP_COST}М",
                            onClick = { onPurifySin(sin.type) },
                            enabled = canAffordPurify,
                            color = if (canAffordPurify) SanityCyan else SurfaceIron,
                            textColor = if (canAffordPurify) VoidBlack else AshGrey,
                            testTag = "btn_purify_sin_${sin.type.name.lowercase()}"
                        )
                    }
                }
            }
        }
    }
}
