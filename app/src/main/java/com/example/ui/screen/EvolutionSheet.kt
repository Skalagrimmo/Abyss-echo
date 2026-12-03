package com.example.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.EvolutionEngine
import com.example.engine.SlotIntegrationPreview
import com.example.engine.SoundSynthesizer
import com.example.model.*
import com.example.ui.components.PixelCard
import com.example.ui.components.RetroButton
import com.example.ui.theme.*

private enum class EvolutionTab {
    BIO_BANK,
    LABORATORY
}

@Composable
fun EvolutionSheet(
    player: Player,
    onAcquireMutation: (Mutation) -> Unit,
    activeSlotPulse: SlotIntegrationPulseFx? = null,
    onIntegrateBioBank: (String) -> Unit = {},
    onSalvageBioBank: (String) -> Unit = {},
    onRemoveSlot: (MutationSlot) -> Unit = {},
    onStabilize: () -> Unit = {},
    onPurifySin: (EvolutionSinType) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var activeTab by remember {
        mutableStateOf(
            if (player.harvestedOrgans.isNotEmpty()) EvolutionTab.BIO_BANK else EvolutionTab.LABORATORY
        )
    }
    var selectedCategory by remember { mutableStateOf<MutationCategory?>(null) }
    var inspectedSlot by remember { mutableStateOf<MutationSlot?>(null) }
    var focusTarget by remember { mutableStateOf<EvolutionFocusTarget>(EvolutionFocusTarget.None) }
    var slotsRowLeftPx by remember { mutableStateOf(0f) }
    var slotsRowWidthPx by remember { mutableStateOf(0f) }
    val slotAnchorXFractions = remember { mutableStateMapOf<MutationSlot, Float>() }

    val synergies = remember(player.activeMutations.toList()) {
        EvolutionEngine.computeBranchSynergies(player)
    }
    val synergyGraph = remember(
        player.activeMutations.toList(),
        player.corruption,
        player.sanity,
        focusTarget
    ) {
        EvolutionEngine.analyzeSynergyLinks(player, focusTarget)
    }
    val stabilityReport = remember(
        player.activeMutations.toList(),
        player.activeSins.toList(),
        player.overheatPressure,
        player.essence,
        player.corruption,
        player.sanity,
        player.biomass,
        player.scrap
    ) {
        EvolutionEngine.evaluateStability(player)
    }
    val isOverheated = stabilityReport.isOverheated
    var wasOverheated by remember { mutableStateOf(false) }
    val coolingPulseProgress = remember { Animatable(0f) }

    LaunchedEffect(isOverheated) {
        if (isOverheated && !wasOverheated) {
            SoundSynthesizer.playOverheatPulse()
            coolingPulseProgress.snapTo(0f)
        } else if (!isOverheated && wasOverheated) {
            coolingPulseProgress.snapTo(0.02f)
            coolingPulseProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = LinearOutSlowInEasing)
            )
            coolingPulseProgress.snapTo(0f)
        }
        wasOverheated = isOverheated
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🧬 ЛАБОРАТОРІЯ ЕВОЛЮЦІЇ",
                    color = if (isOverheated) BloodCrimson else EldritchViolet,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                RetroButton(
                    text = "НАЗАД",
                    onClick = onBack,
                    color = SurfaceVariantIron,
                    textColor = BoneIvory,
                    testTag = "btn_back_evolution"
                )
            }

            AnimatedVisibility(visible = isOverheated) {
                Column {
                    Spacer(modifier = Modifier.height(6.dp))
                    OverheatAlertBanner(
                        overallPercent = stabilityReport.overallPercent,
                        canStabilize = stabilityReport.stabilizationPlan.canStabilize
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

        // Resources & Vitals Strip
        PixelCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = BorderMetal,
            backgroundColor = SurfaceIron
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                ResourceMetric("БІОМАСА", "${player.biomass}", ToxicGreen)
                ResourceMetric("БРУХТ", "${player.scrap}", ForgeAmber)
                ResourceMetric("ГЛУЗД", "${player.sanity}", SanityCyan)
                ResourceMetric("СПОТВОР.", "${player.corruption}%", EldritchViolet)
                ResourceMetric("ЕСЕНЦ.", "${player.essence}", SanityCyan)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("❤️ ${player.maxHp}", color = BloodCrimson, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("🛡️ ${player.totalArmor()}", color = SanityCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("⚔️ ${player.totalAttackPower()}", color = ForgeAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("⚡ ${player.maxAp} ОД", color = ToxicGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text("👁️ ${player.fovRadius}", color = BoneIvory, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Biomechanical Stability Console + Stabilization Action
        OrganismStabilityConsoleCard(
            report = stabilityReport,
            onStabilize = onStabilize
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Overheat Sin Tattoos & Ritual Purification Console
        SinTattoosConsoleCard(
            player = player,
            onPurifySin = onPurifySin
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Anatomical Slots (5 Slots with Tier I-III, Stability Micro-Bar & Interactive Synergy Circuit)
        Text(
            text = "АНАТОМІЧНІ СЛОТИ (${player.activeMutations.size}/5) — ЗВ'ЯЗКИ СИНЕРГІЙ:",
            color = AshGrey,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.height(2.dp))
        SynergyConduitRail(
            report = synergyGraph,
            focusTarget = focusTarget,
            slotAnchorXFractions = slotAnchorXFractions
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    slotsRowLeftPx = coords.positionInRoot().x
                    slotsRowWidthPx = coords.size.width.toFloat()
                },
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val overheatSeverity = EvolutionEngine.overheatSeverityForStability(stabilityReport.overallPercent)
            MutationSlot.entries.forEach { slot ->
                val activeInSlot = player.activeMutations.find { it.slot == slot }
                val isSlotFocused = inspectedSlot == slot ||
                    (focusTarget as? EvolutionFocusTarget.SelectedSlot)?.slot == slot
                AnimatedAnatomicalSlotCard(
                    slot = slot,
                    activeMutation = activeInSlot,
                    isInspected = isSlotFocused,
                    pulseFx = activeSlotPulse,
                    stabilityReport = stabilityReport.slotReports[slot],
                    isSynergyHighlighted = slot in synergyGraph.highlightedSlots,
                    isSynergyConflict = slot in synergyGraph.conflictingSlots,
                    isOverheated = isOverheated,
                    overheatSeverity = overheatSeverity,
                    engravedSin = player.activeSins.find { it.type.boundSlot == slot },
                    onClick = {
                        SoundSynthesizer.playUiClick()
                        val togglingOff = (focusTarget as? EvolutionFocusTarget.SelectedSlot)?.slot == slot
                        if (togglingOff) {
                            focusTarget = EvolutionFocusTarget.None
                            inspectedSlot = null
                        } else {
                            focusTarget = EvolutionFocusTarget.SelectedSlot(slot)
                            inspectedSlot = slot
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .onGloballyPositioned { coords ->
                            if (slotsRowWidthPx > 1f) {
                                val centerX = coords.positionInRoot().x + coords.size.width * 0.5f
                                slotAnchorXFractions[slot] = ((centerX - slotsRowLeftPx) / slotsRowWidthPx).coerceIn(0.02f, 0.98f)
                            }
                        }
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        SynergyTelemetryBar(
            report = synergyGraph,
            focusTarget = focusTarget,
            onClearFocus = {
                SoundSynthesizer.playUiClick()
                focusTarget = EvolutionFocusTarget.None
                inspectedSlot = null
            }
        )

        // Expanded Slot Inspector with Per-Slot Stability Diagnostic
        val inspectedMutation = inspectedSlot?.let { s -> player.activeMutations.find { it.slot == s } }
        val inspectedStability = inspectedSlot?.let { s -> stabilityReport.slotReports[s] }
        AnimatedVisibility(visible = inspectedMutation != null) {
            if (inspectedMutation != null) {
                val slotTierColor = stabilityTierColor(inspectedStability?.tier ?: StabilityTier.OPTIMAL)
                Spacer(modifier = Modifier.height(6.dp))
                PixelCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = EldritchViolet,
                    backgroundColor = SurfaceVariantIron
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${inspectedMutation.name} [Ранг ${inspectedMutation.tierRoman()}]",
                                    color = BoneIvory,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (inspectedStability != null) {
                                    Text(
                                        text = "${inspectedStability.stabilityPercent}%",
                                        color = slotTierColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            if (inspectedStability != null) {
                                Text(
                                    text = "🩺 ${inspectedStability.tier.title}: ${inspectedStability.diagnosticNote}",
                                    color = slotTierColor,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Text(
                                text = "✨ ${inspectedMutation.passiveDescription ?: inspectedMutation.trait.passiveSummary}",
                                color = ForgeAmber,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = buildScaledStatsSummary(inspectedMutation),
                                color = SanityCyan,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            val inspectedSin = player.activeSins.find { it.type.boundSlot == inspectedMutation.slot }
                            if (inspectedSin != null) {
                                Text(
                                    text = "⛧ Тавро: ${inspectedSin.type.title} (${inspectedSin.type.debuffSummary})",
                                    color = BloodCrimson,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        RetroButton(
                            text = "ВИЛУЧИТИ",
                            onClick = {
                                onRemoveSlot(inspectedMutation.slot)
                                inspectedSlot = null
                                focusTarget = EvolutionFocusTarget.None
                            },
                            color = BloodCrimson,
                            textColor = BoneIvory,
                            testTag = "btn_remove_slot"
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Branch Synergies Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            synergies.forEach { syn ->
                val synColor = when (syn.category) {
                    MutationCategory.CHTHONIC_FLESH -> ToxicGreen
                    MutationCategory.IRON_CYBERNETICS -> ForgeAmber
                    MutationCategory.OCCULT_SIGIL -> EldritchViolet
                }
                val isActive = syn.minorActive || syn.apexActive
                val isBranchFocused = (focusTarget as? EvolutionFocusTarget.SelectedBranch)?.category == syn.category
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("synergy_badge_${syn.category.name.lowercase()}")
                        .clip(CutCornerShape(4.dp))
                        .background(
                            when {
                                isBranchFocused -> synColor.copy(alpha = 0.28f)
                                isActive -> synColor.copy(alpha = 0.14f)
                                else -> AbyssalDark
                            }
                        )
                        .border(
                            if (isBranchFocused) 2.dp else 1.dp,
                            when {
                                isBranchFocused -> BoneIvory
                                syn.apexActive -> synColor
                                syn.minorActive -> synColor.copy(alpha = 0.7f)
                                else -> BorderMetal
                            },
                            CutCornerShape(4.dp)
                        )
                        .clickable {
                            SoundSynthesizer.playUiClick()
                            inspectedSlot = null
                            focusTarget = if (isBranchFocused) {
                                EvolutionFocusTarget.None
                            } else {
                                EvolutionFocusTarget.SelectedBranch(syn.category)
                            }
                        }
                        .padding(6.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = syn.title.substringBefore(" "),
                                color = if (isActive) synColor else AshGrey,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "${syn.equippedCount}/3",
                                color = if (syn.apexActive) ForgeAmber else if (syn.minorActive) synColor else AshGrey,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Text(
                            text = when {
                                syn.apexActive -> "АПЕКС: ${syn.apexDesc.substringAfter(": ")}"
                                syn.minorActive -> "АКТ: ${syn.minorDesc.substringAfter(": ")}"
                                else -> "2+: ${syn.minorDesc.substringAfter(": ")}"
                            },
                            color = if (isActive) BoneIvory else AshGrey.copy(alpha = 0.7f),
                            fontSize = 8.sp,
                            lineHeight = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Primary Mode Tabs: BIO_BANK vs LABORATORY
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("tab_bio_bank")
                    .clip(CutCornerShape(4.dp))
                    .background(if (activeTab == EvolutionTab.BIO_BANK) SanityCyan else SurfaceVariantIron)
                    .border(1.5.dp, if (activeTab == EvolutionTab.BIO_BANK) BoneIvory else BorderMetal, CutCornerShape(4.dp))
                    .clickable { activeTab = EvolutionTab.BIO_BANK }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🧫 БІО-БАНК (${player.harvestedOrgans.size})",
                    color = if (activeTab == EvolutionTab.BIO_BANK) VoidBlack else BoneIvory,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("tab_laboratory")
                    .clip(CutCornerShape(4.dp))
                    .background(if (activeTab == EvolutionTab.LABORATORY) ForgeAmber else SurfaceVariantIron)
                    .border(1.5.dp, if (activeTab == EvolutionTab.LABORATORY) BoneIvory else BorderMetal, CutCornerShape(4.dp))
                    .clickable { activeTab = EvolutionTab.LABORATORY }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🧬 ЛАБОРАТОРІЯ",
                    color = if (activeTab == EvolutionTab.LABORATORY) VoidBlack else BoneIvory,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (activeTab == EvolutionTab.BIO_BANK) {
            if (player.harvestedOrgans.isEmpty()) {
                PixelCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = BorderMetal,
                    backgroundColor = AbyssalDark
                ) {
                    Text(
                        text = "🧫 БІО-БАНК ПОРОЖНІЙ",
                        color = SanityCyan,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Перемагайте ворогів у підземеллі та зберігайте їхні органи в Біо-банк, щоб пізніше інтегрувати у вільні слоти або еволюціонувати білд до III рангу.",
                        color = AshGrey,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(player.harvestedOrgans, key = { it.id }) { organ ->
                        val organMut = organ.toMutation()
                        val preview = EvolutionEngine.previewIntegration(player, organMut)
                        val cardHint = EvolutionEngine.evaluateCandidateSynergyHint(player, organMut)
                        val isCardSelected = (focusTarget as? EvolutionFocusTarget.SelectedMutation)
                            ?.let { it.fromBioBank && it.mutation.id == organMut.id && it.mutation.name == organMut.name } == true
                        val matchesBranchFilter = (focusTarget as? EvolutionFocusTarget.SelectedBranch)?.category == organ.category
                        val matchesSlotFocus = (focusTarget as? EvolutionFocusTarget.SelectedSlot)?.slot == organ.slot

                        val branchColor = when (organ.category) {
                            MutationCategory.CHTHONIC_FLESH -> ToxicGreen
                            MutationCategory.IRON_CYBERNETICS -> ForgeAmber
                            MutationCategory.OCCULT_SIGIL -> EldritchViolet
                        }
                        val (actionText, actionColor, canIntegrate) = when (preview) {
                            is SlotIntegrationPreview.NewSlot -> Triple("ІНТЕГРУВАТИ [I]", branchColor, true)
                            is SlotIntegrationPreview.UpgradeRank -> Triple("ЕВОЛЮЦІЯ [${preview.nextTier}]", SanityCyan, true)
                            is SlotIntegrationPreview.ReplaceOrgan -> Triple("ЗАМІНИТИ", ForgeAmber, true)
                            is SlotIntegrationPreview.MaxRankConflict -> Triple("МАКС. III", AshGrey, false)
                        }

                        PixelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("card_biobank_${organ.id}")
                                .clickable {
                                    SoundSynthesizer.playUiClick()
                                    inspectedSlot = null
                                    focusTarget = if (isCardSelected) {
                                        EvolutionFocusTarget.None
                                    } else {
                                        EvolutionFocusTarget.SelectedMutation(organMut, fromBioBank = true)
                                    }
                                },
                            borderColor = when {
                                isCardSelected -> BoneIvory
                                matchesBranchFilter || matchesSlotFocus -> SanityCyan
                                else -> branchColor
                            },
                            borderWidth = if (isCardSelected) 2.5.dp else 2.dp,
                            backgroundColor = if (isCardSelected) SurfaceVariantIron else SurfaceIron
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = organ.name,
                                    color = BoneIvory,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "[${organ.slot.title.substringBefore(" /")}]",
                                    color = branchColor,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Text(
                                text = "Джерело: ${organ.enemyTitle} • ${organ.category.title}",
                                color = AshGrey,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = organ.subtitle,
                                color = BoneIvory.copy(alpha = 0.85f),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            CandidateSynergyHintRow(
                                hint = cardHint,
                                branchColor = branchColor,
                                isSelected = isCardSelected
                            )
                            if (canIntegrate) {
                                val organDelta = EvolutionEngine.previewStabilityDelta(
                                    player = player,
                                    candidate = organMut,
                                    deductCosts = false
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                StabilityDeltaBadge(delta = organDelta)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RetroButton(
                                    text = actionText,
                                    onClick = {
                                        onIntegrateBioBank(organ.id)
                                        focusTarget = EvolutionFocusTarget.SelectedSlot(organ.slot)
                                        inspectedSlot = organ.slot
                                    },
                                    enabled = canIntegrate,
                                    color = actionColor,
                                    textColor = VoidBlack,
                                    modifier = Modifier.weight(1f),
                                    testTag = "btn_biobank_equip_${organ.id}"
                                )
                                RetroButton(
                                    text = "♻️ +${organ.salvageBiomass}Б/+${organ.salvageScrap}М",
                                    onClick = { onSalvageBioBank(organ.id) },
                                    color = SurfaceVariantIron,
                                    textColor = ToxicGreen,
                                    modifier = Modifier.weight(1f),
                                    testTag = "btn_biobank_salvage_${organ.id}"
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Category Filter Tabs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val allCats = listOf<MutationCategory?>(null) + MutationCategory.entries
                allCats.forEach { cat ->
                    val isSelected = selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(CutCornerShape(4.dp))
                            .background(if (isSelected) ForgeAmber else SurfaceVariantIron)
                            .border(1.dp, if (isSelected) BoneIvory else BorderMetal, CutCornerShape(4.dp))
                            .clickable { selectedCategory = cat }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cat?.title?.take(8) ?: "Всі",
                            color = if (isSelected) VoidBlack else BoneIvory,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val displayedMutations = MutationCatalog.allMutations.filter {
                selectedCategory == null || it.category == selectedCategory
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(displayedMutations, key = { it.id }) { mutation ->
                    val preview = EvolutionEngine.previewIntegration(player, mutation)
                    val canAfford = EvolutionEngine.canAfford(player, mutation)
                    val isMaxed = preview is SlotIntegrationPreview.MaxRankConflict
                    val cardHint = EvolutionEngine.evaluateCandidateSynergyHint(player, mutation)
                    val isCardSelected = (focusTarget as? EvolutionFocusTarget.SelectedMutation)
                        ?.let { !it.fromBioBank && it.mutation.id == mutation.id } == true
                    val matchesBranchFilter = (focusTarget as? EvolutionFocusTarget.SelectedBranch)?.category == mutation.category
                    val matchesSlotFocus = (focusTarget as? EvolutionFocusTarget.SelectedSlot)?.slot == mutation.slot
                    val branchColor = when (mutation.category) {
                        MutationCategory.CHTHONIC_FLESH -> ToxicGreen
                        MutationCategory.IRON_CYBERNETICS -> ForgeAmber
                        MutationCategory.OCCULT_SIGIL -> EldritchViolet
                    }

                    val (btnText, btnColor) = when (preview) {
                        is SlotIntegrationPreview.NewSlot -> "ПРИЩЕПИТИ [I]" to ForgeAmber
                        is SlotIntegrationPreview.UpgradeRank -> "ЕВОЛЮЦІЯ [${preview.nextTier}]" to SanityCyan
                        is SlotIntegrationPreview.ReplaceOrgan -> "ЗАМІНИТИ" to BloodCrimson
                        is SlotIntegrationPreview.MaxRankConflict -> "РАНГ III" to AshGrey
                    }

                    PixelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_mutation_${mutation.id}")
                            .clickable {
                                SoundSynthesizer.playUiClick()
                                inspectedSlot = null
                                focusTarget = if (isCardSelected) {
                                    EvolutionFocusTarget.None
                                } else {
                                    EvolutionFocusTarget.SelectedMutation(mutation, fromBioBank = false)
                                }
                            },
                        borderColor = when {
                            isCardSelected -> BoneIvory
                            matchesBranchFilter || matchesSlotFocus -> SanityCyan
                            isMaxed -> EldritchViolet
                            preview is SlotIntegrationPreview.UpgradeRank -> SanityCyan
                            canAfford -> ForgeAmber
                            else -> BorderMetal
                        },
                        borderWidth = if (isCardSelected) 2.5.dp else 2.dp,
                        backgroundColor = if (isCardSelected || isMaxed) SurfaceVariantIron else SurfaceIron
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = mutation.name,
                                        color = BoneIvory,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "[${mutation.slot.title.substringBefore(" /")}]",
                                        color = AshGrey,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                if (preview is SlotIntegrationPreview.ReplaceOrgan) {
                                    Text(
                                        text = "Замінить: ${preview.existing.name}",
                                        color = BloodCrimson,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = mutation.description,
                                    color = AshGrey,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (mutation.passiveDescription != null) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "✨ Ефект: ${mutation.passiveDescription}",
                                        color = ForgeAmber,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (mutation.biomassCost > 0) {
                                        Text("Біо: ${mutation.biomassCost}", color = ToxicGreen, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                                    }
                                    if (mutation.scrapCost > 0) {
                                        Text("Брухт: ${mutation.scrapCost}", color = ForgeAmber, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                                    }
                                    if (mutation.sanityCost > 0) {
                                        Text("Глузд: -${mutation.sanityCost}", color = SanityCyan, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                                    }
                                    Text("Спотв: +${mutation.corruptionIncrease}%", color = EldritchViolet, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                CandidateSynergyHintRow(
                                    hint = cardHint,
                                    branchColor = branchColor,
                                    isSelected = isCardSelected
                                )
                                if (!isMaxed) {
                                    val stabilityDelta = EvolutionEngine.previewStabilityDelta(
                                        player = player,
                                        candidate = mutation,
                                        deductCosts = true
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    StabilityDeltaBadge(delta = stabilityDelta)
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            RetroButton(
                                text = btnText,
                                onClick = {
                                    onAcquireMutation(mutation)
                                    focusTarget = EvolutionFocusTarget.SelectedSlot(mutation.slot)
                                    inspectedSlot = mutation.slot
                                },
                                enabled = canAfford && !isMaxed,
                                color = btnColor,
                                textColor = if (btnColor == BloodCrimson) BoneIvory else VoidBlack,
                                testTag = "btn_mutate_${mutation.id}"
                            )
                        }
                    }
                }
            }
        }
        }

        OverheatScreenOverlay(
            isOverheated = isOverheated,
            coolingPulseProgress = coolingPulseProgress.value,
            overallPercent = stabilityReport.overallPercent
        )
    }
}

@Composable
private fun CandidateSynergyHintRow(
    hint: MutationCardSynergyHint,
    branchColor: Color,
    isSelected: Boolean
) {
    val hasBadge = isSelected ||
        hint.sameBranchSlotCount > 0 ||
        hint.comboMatches.isNotEmpty() ||
        hint.conflictNote != null
    if (!hasBadge) return

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier
                    .background(BoneIvory.copy(alpha = 0.16f), CutCornerShape(2.dp))
                    .border(1.dp, BoneIvory, CutCornerShape(2.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "👁️ СХЕМА",
                    color = BoneIvory,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        if (hint.sameBranchSlotCount > 0) {
            Box(
                modifier = Modifier
                    .background(branchColor.copy(alpha = 0.16f), CutCornerShape(2.dp))
                    .border(1.dp, branchColor.copy(alpha = 0.8f), CutCornerShape(2.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "🔗 +${hint.sameBranchSlotCount} гілка",
                    color = branchColor,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        hint.comboMatches.firstOrNull()?.let { combo ->
            Box(
                modifier = Modifier
                    .background(SanityCyan.copy(alpha = 0.16f), CutCornerShape(2.dp))
                    .border(1.dp, SanityCyan, CutCornerShape(2.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "⚡ $combo",
                    color = SanityCyan,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        hint.conflictNote?.let { conflict ->
            val warnColor = if (hint.breaksExistingSynergy) BloodCrimson else SlagEmber
            Box(
                modifier = Modifier
                    .background(warnColor.copy(alpha = 0.16f), CutCornerShape(2.dp))
                    .border(1.dp, warnColor, CutCornerShape(2.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "⚠ $conflict",
                    color = warnColor,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun ResourceMetric(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = color, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
        Text(value, color = BoneIvory, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}


private fun buildScaledStatsSummary(m: Mutation): String {
    val parts = mutableListOf<String>()
    if (m.effectiveMaxHp() > 0) parts.add("+${m.effectiveMaxHp()} ОЗ")
    if (m.effectiveArmor() > 0) parts.add("+${m.effectiveArmor()} Броня")
    if (m.effectiveAttackPower() > 0) parts.add("+${m.effectiveAttackPower()} Атака")
    if (m.effectiveBonusAp() > 0) parts.add("+${m.effectiveBonusAp()} ОД")
    if (m.effectiveFov() > 0) parts.add("+${m.effectiveFov()} Огляд")
    return if (parts.isEmpty()) "Спеціальний тригер активний" else parts.joinToString(" • ")
}
