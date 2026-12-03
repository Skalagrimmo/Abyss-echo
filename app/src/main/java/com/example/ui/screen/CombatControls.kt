package com.example.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.SoundSynthesizer
import com.example.model.*
import com.example.ui.components.ComboDisplay
import com.example.ui.components.PixelCard
import com.example.ui.components.RetroButton
import com.example.ui.theme.*

@Composable
fun CombatControls(
    player: Player,
    enemies: List<Enemy>,
    targetEnemyId: String?,
    selectedSkill: CombatSkill,
    tacticalGrid: TacticalGridState = TacticalGridState(),
    targetForecast: TargetDamageForecast? = null,
    onMove: (Int, Int) -> Unit,
    onSelectSkill: (CombatSkill) -> Unit,
    onAttackTarget: (Enemy, CombatSkill) -> Unit,
    onEndTurn: () -> Unit,
    onOpenEvolution: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenCodex: () -> Unit,
    modifier: Modifier = Modifier
) {
    val targetEnemy = enemies.find { it.id == targetEnemyId } ?: enemies.firstOrNull()
    val haptics = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceIron)
            .border(2.dp, BorderMetal, CutCornerShape(4.dp))
            .padding(8.dp)
    ) {
        // Target banner + AP & Combo Status
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Target Info + Forecast Line
            if (targetEnemy != null) {
                val activeForecast = targetForecast?.takeIf { it.enemyId == targetEnemy.id }
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 6.dp)
                        .background(VoidBlack, CutCornerShape(3.dp))
                        .border(
                            1.dp,
                            when {
                                activeForecast?.isInRange == true && activeForecast.isGuaranteedLethal -> ToxicGreen
                                activeForecast?.isInRange == true && activeForecast.canAffordAp -> BloodCrimson
                                else -> BloodCrimson.copy(alpha = 0.65f)
                            },
                            CutCornerShape(3.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "🎯 ${targetEnemy.archetype.title}",
                            color = BoneIvory,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${targetEnemy.currentHp}/${targetEnemy.maxHp} ❤️",
                            color = BloodCrimson,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    if (activeForecast != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        val dmgText = if (activeForecast.minDamage == activeForecast.maxDamage) {
                            "${activeForecast.maxDamage}"
                        } else {
                            "${activeForecast.minDamage}–${activeForecast.maxDamage}"
                        }
                        val statusColor = when {
                            !activeForecast.isInRange || !activeForecast.canAffordAp -> AshGrey
                            activeForecast.isGuaranteedLethal -> ToxicGreen
                            else -> ForgeAmber
                        }
                        val forecastLabel = when {
                            !activeForecast.canAffordAp -> "⏳ БРАК ОД • ОЦІНКА: $dmgText (🛡${activeForecast.armorBlocked})"
                            !activeForecast.isInRange -> "🎯 ПОЗА ЗОНОЮ • $dmgText (🛡${activeForecast.armorBlocked})"
                            else -> "⚔️ ПРОГНОЗ: $dmgText (Крит ${activeForecast.critChancePercent}%)"
                        }
                        val lethalTag = when {
                            activeForecast.isGuaranteedLethal -> "💀 ФАТАЛЬНО"
                            activeForecast.isPotentialLethal -> "⚡ КРИТ ВБ'Є"
                            else -> null
                        }
                        Row(
                            modifier = Modifier.testTag("target_damage_forecast"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = forecastLabel,
                                color = statusColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            if (lethalTag != null) {
                                Text(
                                    text = lethalTag,
                                    color = if (activeForecast.isGuaranteedLethal) ToxicGreen else ForgeAmber,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Спокій у секторі",
                    color = AshGrey,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            // AP Gauge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "ОД:",
                    color = BoneIvory,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                for (i in 1..player.maxAp) {
                    val isAvailable = i <= player.currentAp
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(
                                if (isAvailable) SanityCyan else VoidBlack,
                                CutCornerShape(2.dp)
                            )
                            .border(1.dp, if (isAvailable) BoneIvory else BorderMetal, CutCornerShape(2.dp))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Combo chain status + unit tactical range telemetry
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ComboDisplay(comboStage = player.comboStage, comboHits = player.comboHits)

            Row(
                modifier = Modifier
                    .testTag("tactical_range_telemetry")
                    .background(VoidBlack.copy(alpha = 0.8f), CutCornerShape(4.dp))
                    .border(1.dp, BorderMetal, CutCornerShape(4.dp))
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val strideTag = if (tacticalGrid.freeStrideRemaining > 0) "+${tacticalGrid.freeStrideRemaining}⚡" else ""
                Text(
                    text = "КРОК:${tacticalGrid.maxMoveSteps}$strideTag",
                    color = if (tacticalGrid.maxMoveSteps > 0) SanityCyan else AshGrey,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "АТК:${tacticalGrid.effectiveAttackRange}",
                    color = if (tacticalGrid.canAffordSkill) ForgeAmber else AshGrey,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Skills bar
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(player.knownSkills) { skill ->
                val isSelected = skill.id == selectedSkill.id
                val canAfford = player.currentAp >= skill.apCost

                Box(
                    modifier = Modifier
                        .testTag("skill_${skill.id}")
                        .clip(CutCornerShape(4.dp))
                        .background(
                            when {
                                isSelected -> ForgeAmber.copy(alpha = 0.25f)
                                canAfford -> VoidBlack
                                else -> AshGrey.copy(alpha = 0.15f)
                            }
                        )
                        .border(
                            1.5.dp,
                            if (isSelected) ForgeAmber else if (canAfford) BorderMetal else Color.DarkGray,
                            CutCornerShape(4.dp)
                        )
                        .pointerInput(skill.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Enter) {
                                        SoundSynthesizer.playUiClick()
                                    }
                                }
                            }
                        }
                        .clickable(enabled = canAfford) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectSkill(skill)
                            if (targetEnemy != null) {
                                onAttackTarget(targetEnemy, skill)
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(
                                text = skill.name,
                                color = if (canAfford) BoneIvory else AshGrey,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            val distBadge = when (skill.distanceType) {
                                AttackDistanceType.MELEE -> "⚔️1"
                                AttackDistanceType.REACH -> "🗡️2"
                                AttackDistanceType.RANGED -> "🎯${skill.range}"
                                AttackDistanceType.AREA -> "💥${skill.areaRadius * 2 + 1}x${skill.areaRadius * 2 + 1}"
                            }
                            Text(
                                text = "[$distBadge] ⚔️${skill.baseDamage}",
                                color = if (isSelected) ForgeAmber else AshGrey,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${skill.apCost}⚡",
                            color = if (canAfford) SanityCyan else AshGrey,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Bottom action deck: D-Pad on left, quick menu and End Turn on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tactical D-Pad for precise grid movement
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DPadButton("▲", testTag = "dpad_up") { onMove(0, -1) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DPadButton("◀", testTag = "dpad_left") { onMove(-1, 0) }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(VoidBlack, CutCornerShape(4.dp))
                            .border(1.dp, BorderMetal, CutCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "✚", color = AshGrey, fontSize = 12.sp)
                    }
                    DPadButton("▶", testTag = "dpad_right") { onMove(1, 0) }
                }
                DPadButton("▼", testTag = "dpad_down") { onMove(0, 1) }
            }

            // Central / Right Menu Shortcuts & End Turn
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).padding(start = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RetroButton(
                        text = "🧬 ЕВОЛЮЦІЯ",
                        onClick = onOpenEvolution,
                        color = EldritchViolet,
                        textColor = BoneIvory,
                        testTag = "btn_evolution",
                        modifier = Modifier.weight(1f)
                    )
                    RetroButton(
                        text = "🎒 ІНВЕНТАР",
                        onClick = onOpenInventory,
                        color = SurfaceVariantIron,
                        textColor = BoneIvory,
                        testTag = "btn_inventory",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RetroButton(
                        text = "📜 КОДЕКС",
                        onClick = onOpenCodex,
                        color = SurfaceVariantIron,
                        textColor = AshGrey,
                        testTag = "btn_codex",
                        modifier = Modifier.weight(0.9f)
                    )
                    RetroButton(
                        text = "⏳ ЗАВЕРШИТИ ХІД",
                        onClick = onEndTurn,
                        color = SlagEmber,
                        textColor = BoneIvory,
                        testTag = "btn_end_turn",
                        modifier = Modifier.weight(1.3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DPadButton(
    symbol: String,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .testTag(testTag)
            .clip(CutCornerShape(4.dp))
            .background(SurfaceVariantIron)
            .border(1.5.dp, BorderMetal, CutCornerShape(4.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            color = BoneIvory,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
