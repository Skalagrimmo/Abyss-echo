package com.example.engine

import com.example.model.*

sealed class SlotIntegrationPreview {
    data class NewSlot(val slot: MutationSlot) : SlotIntegrationPreview()
    data class UpgradeRank(val slot: MutationSlot, val current: Mutation, val nextTier: Int) : SlotIntegrationPreview()
    data class ReplaceOrgan(val slot: MutationSlot, val existing: Mutation) : SlotIntegrationPreview()
    data class MaxRankConflict(val slot: MutationSlot, val existing: Mutation) : SlotIntegrationPreview()
}

enum class EvolutionActionType {
    INSTALLED_NEW,
    UPGRADED_RANK,
    REPLACED_EXISTING,
    MAX_RANK_REACHED,
    INSUFFICIENT_RESOURCES
}

data class EvolutionOutcome(
    val success: Boolean,
    val actionType: EvolutionActionType,
    val resultingMutation: Mutation? = null,
    val message: String,
    val unlockedSynergyTitle: String? = null
)

object EvolutionEngine {

    fun previewIntegration(player: Player, candidate: Mutation): SlotIntegrationPreview {
        val existing = player.activeMutations.find { it.slot == candidate.slot }
            ?: return SlotIntegrationPreview.NewSlot(candidate.slot)

        val isSameLineage = existing.id == candidate.id ||
            (existing.trait != EvolutionTrait.NONE && existing.trait == candidate.trait) ||
            (existing.name == candidate.name && existing.category == candidate.category)

        return if (isSameLineage) {
            if (existing.tier < 3) {
                SlotIntegrationPreview.UpgradeRank(candidate.slot, existing, existing.tier + 1)
            } else {
                SlotIntegrationPreview.MaxRankConflict(candidate.slot, existing)
            }
        } else {
            SlotIntegrationPreview.ReplaceOrgan(candidate.slot, existing)
        }
    }

    fun canAfford(player: Player, mutation: Mutation): Boolean {
        val sanityReq = mutation.sanityCost.coerceAtLeast(0)
        return player.biomass >= mutation.biomassCost &&
            player.scrap >= mutation.scrapCost &&
            player.sanity >= sanityReq
    }

    fun integrateMutation(
        player: Player,
        candidate: Mutation,
        deductCosts: Boolean = false
    ): EvolutionOutcome {
        if (deductCosts && !canAfford(player, candidate)) {
            return EvolutionOutcome(
                success = false,
                actionType = EvolutionActionType.INSUFFICIENT_RESOURCES,
                message = "Недостатньо біомаси, брухту або глузду."
            )
        }

        val prevSynergies = computeBranchSynergies(player)
        val preview = previewIntegration(player, candidate)

        if (preview is SlotIntegrationPreview.MaxRankConflict) {
            return EvolutionOutcome(
                success = false,
                actionType = EvolutionActionType.MAX_RANK_REACHED,
                resultingMutation = preview.existing,
                message = "Слот [${candidate.slot.title}] вже еволюціонував до III рангу."
            )
        }

        if (deductCosts) {
            player.biomass = (player.biomass - candidate.biomassCost).coerceAtLeast(0)
            player.scrap = (player.scrap - candidate.scrapCost).coerceAtLeast(0)
            if (candidate.sanityCost > 0) {
                player.sanity = (player.sanity - candidate.sanityCost).coerceAtLeast(0)
            } else if (candidate.sanityCost < 0) {
                player.sanity = (player.sanity - candidate.sanityCost).coerceAtMost(player.maxSanity)
            }
        }

        val resultMutation: Mutation
        val actionType: EvolutionActionType
        val actionMessage: String

        when (preview) {
            is SlotIntegrationPreview.NewSlot -> {
                resultMutation = candidate.copy(tier = 1, isAcquired = true)
                player.activeMutations.add(resultMutation)
                player.corruption = (player.corruption + candidate.corruptionIncrease).coerceIn(0, player.maxCorruption)
                actionType = EvolutionActionType.INSTALLED_NEW
                actionMessage = "Прищеплено: ${resultMutation.name} [I]"
            }
            is SlotIntegrationPreview.UpgradeRank -> {
                val idx = player.activeMutations.indexOfFirst { it.slot == candidate.slot }
                val existing = preview.current
                resultMutation = existing.copy(
                    tier = preview.nextTier,
                    isAcquired = true,
                    grantedSkillId = existing.grantedSkillId ?: candidate.grantedSkillId,
                    bonusMaxHp = maxOf(existing.bonusMaxHp, candidate.bonusMaxHp),
                    bonusArmor = maxOf(existing.bonusArmor, candidate.bonusArmor),
                    bonusAttackPower = maxOf(existing.bonusAttackPower, candidate.bonusAttackPower),
                    bonusAp = maxOf(existing.bonusAp, candidate.bonusAp),
                    bonusFov = maxOf(existing.bonusFov, candidate.bonusFov)
                )
                if (idx >= 0) {
                    player.activeMutations[idx] = resultMutation
                }
                val extraCorruption = (candidate.corruptionIncrease / 2).coerceAtLeast(1)
                player.corruption = (player.corruption + extraCorruption).coerceIn(0, player.maxCorruption)
                actionType = EvolutionActionType.UPGRADED_RANK
                actionMessage = "Еволюція слота: ${resultMutation.name} [${resultMutation.tierRoman()}]"
            }
            is SlotIntegrationPreview.ReplaceOrgan -> {
                player.activeMutations.removeAll { it.slot == candidate.slot }
                resultMutation = candidate.copy(tier = 1, isAcquired = true)
                player.activeMutations.add(resultMutation)
                val netCorruption = (candidate.corruptionIncrease - preview.existing.corruptionIncrease / 3).coerceAtLeast(2)
                player.corruption = (player.corruption + netCorruption).coerceIn(0, player.maxCorruption)
                actionType = EvolutionActionType.REPLACED_EXISTING
                actionMessage = "Замінено ${preview.existing.name} → ${resultMutation.name} [I]"
            }
            is SlotIntegrationPreview.MaxRankConflict -> {
                return EvolutionOutcome(false, EvolutionActionType.MAX_RANK_REACHED, preview.existing, "Макс. ранг")
            }
        }

        // Unlock skill if present
        val skill = resolveSkillById(resultMutation.grantedSkillId)
        if (skill != null && player.knownSkills.none { it.id == skill.id }) {
            player.knownSkills.add(skill)
        }

        recalculatePlayerStats(player)

        val newSynergies = computeBranchSynergies(player)
        val unlocked = findNewlyUnlockedSynergy(prevSynergies, newSynergies)

        return EvolutionOutcome(
            success = true,
            actionType = actionType,
            resultingMutation = resultMutation,
            message = actionMessage,
            unlockedSynergyTitle = unlocked
        )
    }

    fun convertHarvestOptionToMutation(
        harvest: DefeatedHarvest,
        option: HarvestMutationOption
    ): Mutation = Mutation(
        id = "organ_${option.trait.name.lowercase()}_${option.slot.name.lowercase()}",
        name = option.title,
        description = option.subtitle,
        category = option.category,
        slot = option.slot,
        tier = 1,
        biomassCost = 0,
        scrapCost = 0,
        sanityCost = 0,
        corruptionIncrease = option.corruptionDelta.coerceAtLeast(0),
        bonusMaxHp = option.bonusMaxHp,
        bonusArmor = option.bonusArmor,
        bonusAttackPower = option.bonusAttackPower,
        bonusAp = option.bonusAp,
        bonusFov = option.bonusFov,
        grantedSkillId = option.grantedSkill?.id,
        passiveDescription = option.passiveTrait ?: option.trait.passiveSummary,
        isAcquired = true,
        trait = option.trait,
        sourceArchetype = harvest.enemyArchetype
    )

    fun storeHarvestedOrganInBioBank(
        player: Player,
        harvest: DefeatedHarvest,
        option: HarvestMutationOption
    ): HarvestedOrgan {
        val isCyber = option.category == MutationCategory.IRON_CYBERNETICS
        val organ = HarvestedOrgan(
            id = "bio_${System.currentTimeMillis()}_${player.harvestedOrgans.size}",
            name = option.title,
            subtitle = option.subtitle,
            enemyTitle = harvest.enemyTitle,
            sourceArchetype = harvest.enemyArchetype,
            slot = option.slot,
            category = option.category,
            trait = option.trait,
            bonusMaxHp = option.bonusMaxHp,
            bonusArmor = option.bonusArmor,
            bonusAttackPower = option.bonusAttackPower,
            bonusAp = option.bonusAp,
            bonusFov = option.bonusFov,
            corruptionDelta = option.corruptionDelta,
            sanityDelta = option.sanityDelta,
            grantedSkill = option.grantedSkill,
            passiveTrait = option.passiveTrait,
            salvageBiomass = if (isCyber) 4 else 12,
            salvageScrap = if (isCyber) 14 else 4
        )
        player.harvestedOrgans.add(organ)
        return organ
    }

    fun integrateBioBankOrgan(player: Player, organId: String): EvolutionOutcome {
        val organ = player.harvestedOrgans.find { it.id == organId }
            ?: return EvolutionOutcome(false, EvolutionActionType.INSUFFICIENT_RESOURCES, message = "Орган не знайдено.")
        val outcome = integrateMutation(player, organ.toMutation(), deductCosts = false)
        if (outcome.success) {
            player.harvestedOrgans.removeAll { it.id == organId }
            if (organ.sanityDelta != 0) {
                player.sanity = (player.sanity + organ.sanityDelta).coerceIn(0, player.maxSanity)
            }
        }
        return outcome
    }

    fun salvageBioBankOrgan(player: Player, organId: String): Pair<Int, Int> {
        val organ = player.harvestedOrgans.find { it.id == organId } ?: return 0 to 0
        player.harvestedOrgans.removeAll { it.id == organId }
        player.biomass += organ.salvageBiomass
        player.scrap += organ.salvageScrap
        val bonusEssence = if (organ.category == MutationCategory.OCCULT_SIGIL || organ.sourceArchetype == EnemyArchetype.CRUCIBLE_TITAN) 3 else 1
        player.essence += bonusEssence
        return organ.salvageBiomass to organ.salvageScrap
    }

    fun removeEquippedMutation(player: Player, slot: MutationSlot): Pair<Int, Int> {
        val existing = player.activeMutations.find { it.slot == slot } ?: return 0 to 0
        player.activeMutations.removeAll { it.slot == slot }
        val refundBio = (6 * existing.tier)
        val refundScrap = (6 * existing.tier)
        player.biomass += refundBio
        player.scrap += refundScrap
        recalculatePlayerStats(player)
        return refundBio to refundScrap
    }

    fun recalculatePlayerStats(player: Player) {
        val oldMaxHp = player.maxHp
        val synergies = computeBranchSynergies(player)
        val occultMinorFov = if (synergies.any { it.category == MutationCategory.OCCULT_SIGIL && it.minorActive }) 2 else 0

        val hasGluttonySin = player.activeSins.any { it.type == EvolutionSinType.GLUTTONY }
        val hasAvariceSin = player.activeSins.any { it.type == EvolutionSinType.AVARICE }
        val hasDecaySin = player.activeSins.any { it.type == EvolutionSinType.DECAY }

        val gluttonyHpPenalty = if (hasGluttonySin) 15 else 0
        val newMaxHp = (player.baseMaxHp + player.activeMutations.sumOf { it.effectiveMaxHp() } - gluttonyHpPenalty).coerceAtLeast(20)
        val hpDelta = newMaxHp - oldMaxHp

        player.maxHp = newMaxHp
        if (hpDelta > 0) {
            player.currentHp = (player.currentHp + hpDelta).coerceAtMost(newMaxHp)
        } else if (player.currentHp > newMaxHp) {
            player.currentHp = newMaxHp.coerceAtLeast(1)
        }

        player.maxSanity = if (hasAvariceSin) 90 else 100
        player.sanity = player.sanity.coerceIn(0, player.maxSanity)

        val decayApPenalty = if (hasDecaySin) 1 else 0
        val avariceFovPenalty = if (hasAvariceSin) 2 else 0

        player.armor = player.baseArmor
        player.maxAp = (player.baseMaxAp + player.activeMutations.sumOf { it.effectiveBonusAp() } - decayApPenalty).coerceAtLeast(2)
        player.currentAp = player.currentAp.coerceAtMost(player.maxAp + 2)
        player.fovRadius = (player.baseFovRadius + player.activeMutations.sumOf { it.effectiveFov() } + occultMinorFov - avariceFovPenalty).coerceAtLeast(3)
    }

    fun computeBranchSynergies(player: Player): List<BranchSynergy> {
        val fleshCount = player.activeMutations.count { it.category == MutationCategory.CHTHONIC_FLESH }
        val steelCount = player.activeMutations.count { it.category == MutationCategory.IRON_CYBERNETICS }
        val occultCount = player.activeMutations.count { it.category == MutationCategory.OCCULT_SIGIL }

        return listOf(
            BranchSynergy(
                category = MutationCategory.CHTHONIC_FLESH,
                equippedCount = fleshCount,
                minorActive = fleshCount >= 2,
                apexActive = fleshCount >= 3,
                title = "Симбіоз Плоті",
                minorDesc = "2+: +12% шансу криту та +25% ефекту зцілення.",
                apexDesc = "3+: +4 ОЗ за вбивство та отруєння при кожному криті."
            ),
            BranchSynergy(
                category = MutationCategory.IRON_CYBERNETICS,
                equippedCount = steelCount,
                minorActive = steelCount >= 2,
                apexActive = steelCount >= 3,
                title = "Протокол Сталі",
                minorDesc = "2+: -2 до вхідного фізичного урону.",
                apexDesc = "3+: +3 шипи броні та +1 ОД щодругий хід."
            ),
            BranchSynergy(
                category = MutationCategory.OCCULT_SIGIL,
                equippedCount = occultCount,
                minorActive = occultCount >= 2,
                apexActive = occultCount >= 3,
                title = "Резонанс Гліфів",
                minorDesc = "2+: +15% шкоди навичками та +2 Огляду.",
                apexDesc = "3+: +20% до шкоди та +3 Глузду за критичний удар."
            )
        )
    }

    fun getTraitRank(player: Player, trait: EvolutionTrait): Int {
        val equippedRank = player.activeMutations
            .filter { it.trait == trait }
            .maxOfOrNull { it.tier.coerceIn(1, 3) } ?: 0

        if (equippedRank > 0) return equippedRank

        // Apex synergies can also unlock base rank-1 passive effects
        val synergies = computeBranchSynergies(player)
        if (trait == EvolutionTrait.TOXIC_CRIT &&
            synergies.any { it.category == MutationCategory.CHTHONIC_FLESH && it.apexActive }
        ) {
            return 1
        }
        return 0
    }

    fun isMinorSynergyActive(player: Player, category: MutationCategory): Boolean =
        player.activeMutations.count { it.category == category } >= 2

    fun isApexSynergyActive(player: Player, category: MutationCategory): Boolean =
        player.activeMutations.count { it.category == category } >= 3

    fun resolveSkillById(skillId: String?): CombatSkill? = when (skillId) {
        "skill_siphon_lash" -> SkillCatalog.siphonLash
        "skill_piston_slam" -> SkillCatalog.pistonSlam
        "skill_steam_vent" -> SkillCatalog.steamVent
        "skill_blood_lance" -> SkillCatalog.bloodLance
        "skill_void_gaze" -> SkillCatalog.voidGaze
        else -> null
    }

    private fun findNewlyUnlockedSynergy(
        before: List<BranchSynergy>,
        after: List<BranchSynergy>
    ): String? {
        for (i in after.indices) {
            val prev = before.getOrNull(i) ?: continue
            val next = after[i]
            if (!prev.apexActive && next.apexActive) {
                return "${next.title} (АПЕКС 3/5)"
            }
            if (!prev.minorActive && next.minorActive) {
                return "${next.title} (2/5)"
            }
        }
        return null
    }

    fun stabilityTierForPercent(percent: Int): StabilityTier = when {
        percent >= 75 -> StabilityTier.OPTIMAL
        percent >= 45 -> StabilityTier.STRAINED
        percent >= 20 -> StabilityTier.UNSTABLE
        else -> StabilityTier.COLLAPSE
    }

    fun isOverheated(player: Player): Boolean = evaluateStabilityScoreOnly(player) < 20

    fun isOverheated(report: OrganismStabilityReport): Boolean = report.overallPercent < 20

    /**
     * Progressive overheat severity:
     * - >= 20%: 0.0 (no cracks)
     * - 19% -> 0%: scales smoothly from 0.24f (hairline corner cracks) up to 1.0f (dense molten lattice)
     */
    fun overheatSeverityForStability(overallPercent: Int): Float {
        if (overallPercent >= 20) return 0f
        val deficit = (20 - overallPercent.coerceIn(0, 19)) / 20f
        return (0.20f + 0.80f * deficit).coerceIn(0.20f, 1.0f)
    }

    /**
     * Smoothly maps organism stability (0..100%) to procedural whisper intensity (0.0..1.0):
     * - >= 75%: silent (0.0)
     * - 74..20%: smooth quadratic ramp from ~0.02 up to 0.78
     * - < 20% (Collapse/Overheat): 0.82 rising to 1.0 peak
     */
    fun whisperIntensityForStability(stabilityPercent: Int): Float {
        val clamped = stabilityPercent.coerceIn(0, 100)
        if (clamped >= 75) return 0f
        return if (clamped >= 20) {
            val t = (75 - clamped) / 55f
            (0.08f * t + 0.70f * t * t).coerceIn(0f, 0.78f)
        } else {
            val t = (20 - clamped) / 20f
            (0.82f + 0.18f * t).coerceIn(0.82f, 1.0f)
        }
    }

    fun evaluateStability(player: Player): OrganismStabilityReport {
        val synergies = computeBranchSynergies(player)
        val activeCategories = player.activeMutations.map { it.category }.distinct()
        val activeBranchCount = activeCategories.size

        // Organism-level stability
        val corruptionLoad = (player.corruption * 0.55f).toInt()
        val sanityPenalty = if (player.sanity < 60) ((60 - player.sanity) * 0.5f).toInt() else 0
        val organStrain = player.activeMutations.sumOf { mut ->
            ((mut.tier.coerceIn(1, 3) - 1) * 4) + (mut.corruptionIncrease / 5)
        }
        val branchFriction = when {
            activeBranchCount >= 3 -> 16
            activeBranchCount == 2 -> 7
            else -> 0
        }
        val synergyAnchor = synergies.sumOf { syn ->
            (if (syn.minorActive) 6 else 0) + (if (syn.apexActive) 6 else 0)
        }
        val sinLoad = if (player.activeSins.any { it.type == EvolutionSinType.DECAY }) 5 else 0

        val overallPercent = (100 - corruptionLoad - sanityPenalty - organStrain - branchFriction - sinLoad + synergyAnchor)
            .coerceIn(0, 100)
        val overallTier = stabilityTierForPercent(overallPercent)

        // Per-slot stability breakdown
        val slotReports = MutationSlot.entries.associateWith { slot ->
            val mut = player.activeMutations.find { it.slot == slot }
            if (mut == null) {
                SlotStabilityReport(
                    slot = slot,
                    mutation = null,
                    stabilityPercent = 100,
                    tier = StabilityTier.OPTIMAL,
                    diagnosticNote = "Слот вільний — тканина не навантажена",
                    overloadPenalty = 0,
                    synergyBonus = 0
                )
            } else {
                val sameBranchCount = player.activeMutations.count { it.category == mut.category }
                val organBurden = mut.corruptionIncrease + ((mut.tier.coerceIn(1, 3) - 1) * 8)
                val globalBleed = (player.corruption / 4) + ((60 - player.sanity).coerceAtLeast(0) / 3)
                val slotConflict = if (sameBranchCount == 1 && activeBranchCount >= 2) 12 else 0
                val overloadPenalty = organBurden + globalBleed + slotConflict
                val synergyBonus = when {
                    sameBranchCount >= 3 -> 14
                    sameBranchCount == 2 -> 8
                    else -> 0
                }
                val slotPercent = (100 - overloadPenalty + synergyBonus).coerceIn(0, 100)
                val slotTier = stabilityTierForPercent(slotPercent)
                val note = when {
                    slotTier == StabilityTier.COLLAPSE -> "Критичне перевантаження слоту"
                    sameBranchCount >= 3 -> "Апекс-резонанс гілки стабілізує імплант"
                    sameBranchCount == 2 -> "Парна синергія гілки утримує форму"
                    slotConflict > 0 -> "Конфлікт із сусідніми гілками (-12%)"
                    mut.tier >= 3 -> "Висока напруга III рангу"
                    else -> "Стандартне біомеханічне навантаження"
                }
                SlotStabilityReport(
                    slot = slot,
                    mutation = mut,
                    stabilityPercent = slotPercent,
                    tier = slotTier,
                    diagnosticNote = note,
                    overloadPenalty = overloadPenalty,
                    synergyBonus = synergyBonus
                )
            }
        }

        val stabilizationPlan = buildStabilizationPlan(player, overallPercent)
        return OrganismStabilityReport(
            overallPercent = overallPercent,
            tier = overallTier,
            slotReports = slotReports,
            activeBranchCount = activeBranchCount,
            stabilizationPlan = stabilizationPlan
        )
    }

    private fun buildStabilizationPlan(player: Player, currentStability: Int): StabilizationPlan {
        val biomassCost = (8 + (player.activeMutations.size * 2)).coerceIn(8, 18)
        val scrapCost = (8 + (player.activeMutations.size * 2)).coerceIn(8, 18)
        val needsStabilization = currentStability < 95 && (player.corruption > 0 || player.sanity < player.maxSanity)

        val simulated = player.copy(
            corruption = (player.corruption - 14).coerceIn(0, player.maxCorruption),
            sanity = (player.sanity + 12).coerceIn(0, player.maxSanity),
            activeMutations = player.activeMutations.toMutableList(),
            knownSkills = player.knownSkills.toMutableList()
        )
        val projected = evaluateStabilityScoreOnly(simulated)
        val gain = (projected - currentStability).coerceAtLeast(0)

        if (!needsStabilization || gain == 0) {
            return StabilizationPlan(
                canStabilize = false,
                biomassCost = biomassCost,
                scrapCost = scrapCost,
                corruptionReduction = 0,
                sanityGain = 0,
                projectedStability = currentStability,
                stabilityGain = 0,
                reasonIfUnavailable = "Стабільність уже в оптимумі"
            )
        }

        val hasResources = player.biomass >= biomassCost && player.scrap >= scrapCost
        return StabilizationPlan(
            canStabilize = hasResources,
            biomassCost = biomassCost,
            scrapCost = scrapCost,
            corruptionReduction = (player.corruption - simulated.corruption).coerceAtLeast(0),
            sanityGain = (simulated.sanity - player.sanity).coerceAtLeast(0),
            projectedStability = projected,
            stabilityGain = gain,
            reasonIfUnavailable = if (hasResources) null else "Потрібно $biomassCost Біо / $scrapCost Брухту"
        )
    }

    fun evaluateStabilityScoreOnly(player: Player): Int {
        val synergies = computeBranchSynergies(player)
        val activeBranchCount = player.activeMutations.map { it.category }.distinct().size
        val corruptionLoad = (player.corruption * 0.55f).toInt()
        val sanityPenalty = if (player.sanity < 60) ((60 - player.sanity) * 0.5f).toInt() else 0
        val organStrain = player.activeMutations.sumOf { mut ->
            ((mut.tier.coerceIn(1, 3) - 1) * 4) + (mut.corruptionIncrease / 5)
        }
        val branchFriction = when {
            activeBranchCount >= 3 -> 16
            activeBranchCount == 2 -> 7
            else -> 0
        }
        val synergyAnchor = synergies.sumOf { syn ->
            (if (syn.minorActive) 6 else 0) + (if (syn.apexActive) 6 else 0)
        }
        val sinLoad = if (player.activeSins.any { it.type == EvolutionSinType.DECAY }) 5 else 0
        return (100 - corruptionLoad - sanityPenalty - organStrain - branchFriction - sinLoad + synergyAnchor).coerceIn(0, 100)
    }

    fun previewStabilityDelta(
        player: Player,
        candidate: Mutation,
        deductCosts: Boolean
    ): StabilityIntegrationDelta {
        val beforePercent = evaluateStabilityScoreOnly(player)
        val beforeTier = stabilityTierForPercent(beforePercent)
        val clone = player.copy(
            activeMutations = player.activeMutations.toMutableList(),
            knownSkills = player.knownSkills.toMutableList(),
            harvestedOrgans = player.harvestedOrgans.toMutableList()
        )
        val outcome = integrateMutation(clone, candidate, deductCosts = deductCosts)
        val afterPercent = if (outcome.success) evaluateStabilityScoreOnly(clone) else beforePercent
        return StabilityIntegrationDelta(
            beforePercent = beforePercent,
            afterPercent = afterPercent,
            deltaPercent = afterPercent - beforePercent,
            beforeTier = beforeTier,
            afterTier = stabilityTierForPercent(afterPercent)
        )
    }

    data class StabilizationOutcome(
        val success: Boolean,
        val beforeStability: Int,
        val afterStability: Int,
        val message: String
    )

    fun stabilizeMutations(player: Player): StabilizationOutcome {
        val beforeReport = evaluateStability(player)
        val plan = beforeReport.stabilizationPlan
        if (!plan.canStabilize) {
            return StabilizationOutcome(
                success = false,
                beforeStability = beforeReport.overallPercent,
                afterStability = beforeReport.overallPercent,
                message = plan.reasonIfUnavailable ?: "Неможливо стабілізувати."
            )
        }
        player.biomass = (player.biomass - plan.biomassCost).coerceAtLeast(0)
        player.scrap = (player.scrap - plan.scrapCost).coerceAtLeast(0)
        player.corruption = (player.corruption - plan.corruptionReduction).coerceIn(0, player.maxCorruption)
        player.sanity = (player.sanity + plan.sanityGain).coerceIn(0, player.maxSanity)

        val afterPercent = evaluateStabilityScoreOnly(player)
        return StabilizationOutcome(
            success = true,
            beforeStability = beforeReport.overallPercent,
            afterStability = afterPercent,
            message = "Стабілізовано: ${beforeReport.overallPercent}% → ${afterPercent}% (-${plan.corruptionReduction}% спотв.)"
        )
    }

    data class InstabilityTurnEffect(
        val tier: StabilityTier,
        val hpLost: Int,
        val sanityLost: Int,
        val message: String?
    )

    fun applyInstabilityTurnEffects(player: Player): InstabilityTurnEffect {
        if (player.activeMutations.isEmpty()) {
            return InstabilityTurnEffect(StabilityTier.OPTIMAL, 0, 0, null)
        }
        val report = evaluateStability(player)
        return when (report.tier) {
            StabilityTier.UNSTABLE -> {
                val prevSanity = player.sanity
                player.sanity = (player.sanity - 2).coerceAtLeast(0)
                val lostSanity = (prevSanity - player.sanity).coerceAtLeast(0)
                InstabilityTurnEffect(
                    tier = report.tier,
                    hpLost = 0,
                    sanityLost = lostSanity,
                    message = if (lostSanity > 0) "⚡ Нестабільність мутацій: -$lostSanity 🧠" else null
                )
            }
            StabilityTier.COLLAPSE -> {
                val prevSanity = player.sanity
                val prevHp = player.currentHp
                player.sanity = (player.sanity - 4).coerceAtLeast(0)
                player.currentHp = (player.currentHp - 4).coerceAtLeast(1)
                val lostSanity = (prevSanity - player.sanity).coerceAtLeast(0)
                val lostHp = (prevHp - player.currentHp).coerceAtLeast(0)
                InstabilityTurnEffect(
                    tier = report.tier,
                    hpLost = lostHp,
                    sanityLost = lostSanity,
                    message = "☣️ Колапс симбіозу: -$lostHp ❤️ -$lostSanity 🧠"
                )
            }
            else -> InstabilityTurnEffect(report.tier, 0, 0, null)
        }
    }

    const val SIN_PURIFY_ESSENCE_COST = 5
    const val SIN_PURIFY_BIOMASS_COST = 10
    const val SIN_PURIFY_SCRAP_COST = 10
    const val TURN_OVERHEAT_PRESSURE_GAIN = 35
    const val TURN_COOLING_PRESSURE_RELIEF = 20
    const val OVERLOAD_MUTATION_PRESSURE_GAIN = 50

    private fun tryEngraveNextSin(player: Player, turnCount: Int): EvolutionSin? {
        val existingTypes = player.activeSins.map { it.type }.toSet()
        val unbranded = EvolutionSinType.entries.filter { it !in existingTypes }
        if (unbranded.isEmpty()) return null

        // Prefer engraving onto an occupied anatomical slot first, otherwise pick next available sin
        val occupiedSlots = player.activeMutations.map { it.slot }.toSet()
        val chosen = unbranded.firstOrNull { it.boundSlot in occupiedSlots } ?: unbranded.first()
        val sin = EvolutionSin(type = chosen, engravedTurn = turnCount)
        player.activeSins.add(sin)
        recalculatePlayerStats(player)
        return sin
    }

    fun progressOverheatSinsOnTurn(player: Player, turnCount: Int): SinProgressionOutcome {
        if (!isOverheated(player)) {
            val prev = player.overheatPressure
            player.overheatPressure = (prev - TURN_COOLING_PRESSURE_RELIEF).coerceAtLeast(0)
            return SinProgressionOutcome(
                pressureDelta = player.overheatPressure - prev,
                newPressure = player.overheatPressure
            )
        }

        val prev = player.overheatPressure
        player.overheatPressure = prev + TURN_OVERHEAT_PRESSURE_GAIN
        return resolvePressureThreshold(player, prev, turnCount)
    }

    fun recordOverheatOverload(player: Player, turnCount: Int): SinProgressionOutcome {
        if (!isOverheated(player)) {
            return SinProgressionOutcome(0, player.overheatPressure)
        }
        val prev = player.overheatPressure
        player.overheatPressure = prev + OVERLOAD_MUTATION_PRESSURE_GAIN
        return resolvePressureThreshold(player, prev, turnCount)
    }

    private fun resolvePressureThreshold(
        player: Player,
        prevPressure: Int,
        turnCount: Int
    ): SinProgressionOutcome {
        if (player.overheatPressure >= 100) {
            val engraved = tryEngraveNextSin(player, turnCount)
            if (engraved != null) {
                player.overheatPressure = (player.overheatPressure - 100).coerceIn(0, 99)
                return SinProgressionOutcome(
                    pressureDelta = player.overheatPressure - prevPressure,
                    newPressure = player.overheatPressure,
                    engravedSin = engraved,
                    message = "Тавро оверхіту [${engraved.type.title}]: ${engraved.type.debuffSummary}"
                )
            } else {
                player.overheatPressure = 100
            }
        }
        return SinProgressionOutcome(
            pressureDelta = player.overheatPressure - prevPressure,
            newPressure = player.overheatPressure
        )
    }

    fun canAffordPurifySin(player: Player): Boolean =
        player.essence >= SIN_PURIFY_ESSENCE_COST &&
            player.biomass >= SIN_PURIFY_BIOMASS_COST &&
            player.scrap >= SIN_PURIFY_SCRAP_COST

    fun purifySin(player: Player, sinType: EvolutionSinType): PurifySinOutcome {
        if (player.activeSins.none { it.type == sinType }) {
            return PurifySinOutcome(
                success = false,
                sinType = sinType,
                message = "Татуювання не знайдено."
            )
        }
        if (!canAffordPurifySin(player)) {
            return PurifySinOutcome(
                success = false,
                sinType = sinType,
                message = "Потрібно $SIN_PURIFY_ESSENCE_COST Есенції, $SIN_PURIFY_BIOMASS_COST Біо та $SIN_PURIFY_SCRAP_COST Брухту"
            )
        }

        player.essence -= SIN_PURIFY_ESSENCE_COST
        player.biomass -= SIN_PURIFY_BIOMASS_COST
        player.scrap -= SIN_PURIFY_SCRAP_COST
        player.activeSins.removeAll { it.type == sinType }
        player.overheatPressure = (player.overheatPressure - 30).coerceAtLeast(0)
        recalculatePlayerStats(player)

        return PurifySinOutcome(
            success = true,
            sinType = sinType,
            message = "Очищено: ${sinType.title} знято з [${sinType.boundSlot.title.substringBefore(" /")}]"
        )
    }

    val pairCombos: List<PairComboSpec> = listOf(
        PairComboSpec(
            id = "combo_vampiric_frenzy",
            title = "Кривавий Вампіризм",
            description = "Крити при низькому ОЗ витягують додаткову життєву силу.",
            traitA = EvolutionTrait.SIPHON_CRIT,
            traitB = EvolutionTrait.BLOOD_FRENZY
        ),
        PairComboSpec(
            id = "combo_slag_hammer",
            title = "Шлаковий Гідроудар",
            description = "Удар поршнем розжарює шлак і паливо під ногами.",
            traitA = EvolutionTrait.PISTON_KNOCKBACK,
            traitB = EvolutionTrait.THERMAL_IMMUNITY
        ),
        PairComboSpec(
            id = "combo_toxic_gaze",
            title = "Токсичний Погляд",
            description = "Око Пустоти скеровує кислотні залози на вразливі цілі.",
            traitA = EvolutionTrait.VOID_CRIT_DARKNESS,
            traitB = EvolutionTrait.TOXIC_STEP
        ),
        PairComboSpec(
            id = "combo_void_venom",
            title = "Труйний Приціл",
            description = "Спалах Погляду Пустоти миттєво отруює жертву.",
            traitA = EvolutionTrait.VOID_CRIT_DARKNESS,
            traitB = EvolutionTrait.TOXIC_CRIT
        ),
        PairComboSpec(
            id = "combo_eternal_engine",
            title = "Вічна Моторика",
            description = "Титанова броня врівноважує такт хроно-суглобів.",
            traitA = EvolutionTrait.CLOCKWORK_AP,
            traitB = EvolutionTrait.IRON_MITIGATION
        ),
        PairComboSpec(
            id = "combo_soul_gaze",
            title = "Резонанс Безодні",
            description = "Знищені душі в темряві повертають Глузд і чіткість зору.",
            traitA = EvolutionTrait.SOUL_SIPHON,
            traitB = EvolutionTrait.VOID_CRIT_DARKNESS
        ),
        PairComboSpec(
            id = "combo_chitin_siphon",
            title = "Хижий Хітин",
            description = "Контрудари хітинових шипів живлять щупальця кров'ю.",
            traitA = EvolutionTrait.CHITIN_THORNS,
            traitB = EvolutionTrait.SIPHON_CRIT
        ),
        PairComboSpec(
            id = "combo_titan_carapace",
            title = "Живий Панцир",
            description = "Серце Колоса відрощує зламані хітинові шипи щоходу.",
            traitA = EvolutionTrait.TITAN_CORE,
            traitB = EvolutionTrait.CHITIN_THORNS
        ),
        PairComboSpec(
            id = "combo_adrenaline_drive",
            title = "Адреналіновий Привід",
            description = "Кривавий мантр розганяє шестерні хроно-суглобів.",
            traitA = EvolutionTrait.CLOCKWORK_AP,
            traitB = EvolutionTrait.BLOOD_FRENZY
        ),
        PairComboSpec(
            id = "combo_titan_steam",
            title = "Кипляче Ядро",
            description = "Термічний реактор живить регенерацію Серця Колоса.",
            traitA = EvolutionTrait.TITAN_CORE,
            traitB = EvolutionTrait.THERMAL_IMMUNITY
        )
    )

    fun findPairCombo(traitA: EvolutionTrait, traitB: EvolutionTrait): PairComboSpec? =
        pairCombos.firstOrNull { it.matches(traitA, traitB) }

    fun evaluateCandidateSynergyHint(player: Player, candidate: Mutation): MutationCardSynergyHint {
        val otherSlots = player.activeMutations.filter { it.slot != candidate.slot }
        val sameBranchCount = otherSlots.count { it.category == candidate.category }
        val comboMatches = otherSlots.mapNotNull { other ->
            findPairCombo(candidate.trait, other.trait)?.title
        }.distinct()

        val existingInSlot = player.activeMutations.find { it.slot == candidate.slot }
        val isUpgradeSameOrgan = existingInSlot != null &&
            existingInSlot.category == candidate.category &&
            (existingInSlot.id == candidate.id || existingInSlot.trait == candidate.trait)

        val breaksExisting = existingInSlot != null && !isUpgradeSameOrgan && (
            otherSlots.any { it.category == existingInSlot.category } ||
                otherSlots.any { findPairCombo(existingInSlot.trait, it.trait) != null }
            )

        val resultingBranches = (otherSlots.map { it.category } + candidate.category).distinct().size
        val causesConflict = resultingBranches >= 2 && otherSlots.any { it.category != candidate.category }

        val conflictNote = when {
            breaksExisting && causesConflict -> "Заміна розірве зв'язок і створить тертя гілок"
            breaksExisting -> "Заміна розірве зв'язок слота [${existingInSlot?.name}]"
            causesConflict && resultingBranches >= 3 -> "Конфлікт 3 гілок (-16% стабільності)"
            causesConflict -> "Міжгілкове тертя (-7% стабільності)"
            else -> null
        }

        return MutationCardSynergyHint(
            sameBranchSlotCount = sameBranchCount,
            comboMatches = comboMatches,
            causesBranchConflict = causesConflict,
            breaksExistingSynergy = breaksExisting,
            conflictNote = conflictNote
        )
    }

    fun analyzeSynergyLinks(
        player: Player,
        focus: EvolutionFocusTarget
    ): SynergyGraphReport {
        val equipped = player.activeMutations
        val links = mutableListOf<SynergyLinkSpec>()
        val highlightedSlots = linkedSetOf<MutationSlot>()
        val conflictingSlots = linkedSetOf<MutationSlot>()
        val activeComboTitles = linkedSetOf<String>()
        val previewComboTitles = linkedSetOf<String>()
        val conflictAlerts = linkedSetOf<String>()

        fun addUniqueLink(spec: SynergyLinkSpec) {
            if (links.none {
                    it.kind == spec.kind &&
                        it.state == spec.state &&
                        ((it.fromSlot == spec.fromSlot && it.toSlot == spec.toSlot) ||
                            (it.fromSlot == spec.toSlot && it.toSlot == spec.fromSlot))
                }
            ) {
                links.add(spec)
            }
        }

        // 1. Baseline links among currently equipped organs
        for (i in equipped.indices) {
            for (j in i + 1 until equipped.size) {
                val m1 = equipped[i]
                val m2 = equipped[j]
                val touchesFocusSlot = focus is EvolutionFocusTarget.SelectedSlot &&
                    (focus.slot == m1.slot || focus.slot == m2.slot)
                val matchesBranchFocus = focus is EvolutionFocusTarget.SelectedBranch &&
                    m1.category == focus.category && m2.category == focus.category

                if (m1.category == m2.category) {
                    val isHighlighted = touchesFocusSlot || matchesBranchFocus
                    addUniqueLink(
                        SynergyLinkSpec(
                            id = "branch_${m1.slot.name}_${m2.slot.name}",
                            fromSlot = m1.slot,
                            toSlot = m2.slot,
                            kind = SynergyLinkKind.BRANCH_RESONANCE,
                            state = SynergyLinkState.ACTIVE,
                            category = m1.category,
                            label = m1.category.title.substringBefore(" "),
                            isFocused = isHighlighted
                        )
                    )
                    if (isHighlighted) {
                        highlightedSlots.add(m1.slot)
                        highlightedSlots.add(m2.slot)
                    }
                }

                val combo = findPairCombo(m1.trait, m2.trait)
                if (combo != null) {
                    activeComboTitles.add(combo.title)
                    val isHighlighted = touchesFocusSlot || (focus is EvolutionFocusTarget.SelectedBranch &&
                        (m1.category == focus.category || m2.category == focus.category))
                    addUniqueLink(
                        SynergyLinkSpec(
                            id = "combo_${combo.id}_${m1.slot.name}_${m2.slot.name}",
                            fromSlot = m1.slot,
                            toSlot = m2.slot,
                            kind = SynergyLinkKind.TRAIT_COMBO,
                            state = SynergyLinkState.ACTIVE,
                            category = m1.category,
                            label = combo.title,
                            isFocused = isHighlighted
                        )
                    )
                    if (isHighlighted) {
                        highlightedSlots.add(m1.slot)
                        highlightedSlots.add(m2.slot)
                    }
                }
            }
        }

        val activeBranches = equipped.map { it.category }.distinct()
        val overallStability = evaluateStabilityScoreOnly(player)

        // Baseline cross-branch friction warning if 3 branches active or organism strained/unstable
        if (focus is EvolutionFocusTarget.None && (activeBranches.size >= 3 || (activeBranches.size >= 2 && overallStability < 45))) {
            for (i in equipped.indices) {
                val m1 = equipped[i]
                val opposing = equipped.drop(i + 1).firstOrNull { it.category != m1.category }
                if (opposing != null) {
                    addUniqueLink(
                        SynergyLinkSpec(
                            id = "conflict_base_${m1.slot.name}_${opposing.slot.name}",
                            fromSlot = m1.slot,
                            toSlot = opposing.slot,
                            kind = SynergyLinkKind.CONFLICT_WARNING,
                            state = SynergyLinkState.WARNING,
                            label = "Тертя гілок",
                            isFocused = false
                        )
                    )
                    conflictingSlots.add(m1.slot)
                    conflictingSlots.add(opposing.slot)
                    break
                }
            }
        }

        // 2. Focus-specific projections & conflict indicators
        val focusSummary: String? = when (focus) {
            is EvolutionFocusTarget.None -> {
                if (activeComboTitles.isNotEmpty()) {
                    "Активні комбо: ${activeComboTitles.joinToString(", ")}"
                } else {
                    null
                }
            }
            is EvolutionFocusTarget.SelectedSlot -> {
                highlightedSlots.add(focus.slot)
                val inspected = equipped.find { it.slot == focus.slot }
                if (inspected == null) {
                    "Слот [${focus.slot.title.substringBefore(" /")}] порожній — оберіть мутацію для прев'ю ліній"
                } else {
                    val sameBranchPeers = equipped.filter { it.slot != inspected.slot && it.category == inspected.category }
                    val opposingPeers = equipped.filter { it.slot != inspected.slot && it.category != inspected.category }
                    val slotCombos = equipped.filter { it.slot != inspected.slot }.mapNotNull { other ->
                        findPairCombo(inspected.trait, other.trait)?.title
                    }
                    opposingPeers.firstOrNull()?.let { opp ->
                        addUniqueLink(
                            SynergyLinkSpec(
                                id = "conflict_slot_${inspected.slot.name}_${opp.slot.name}",
                                fromSlot = inspected.slot,
                                toSlot = opp.slot,
                                kind = SynergyLinkKind.CONFLICT_WARNING,
                                state = SynergyLinkState.WARNING,
                                label = "Конфлікт гілок",
                                isFocused = true
                            )
                        )
                        conflictingSlots.add(opp.slot)
                        conflictAlerts.add("Тертя між [${inspected.category.title.substringBefore(" ")}] та [${opp.category.title.substringBefore(" ")}]")
                    }
                    buildString {
                        append("[${inspected.name}]")
                        if (sameBranchPeers.isNotEmpty()) append(" • Гілка: +${sameBranchPeers.size}")
                        if (slotCombos.isNotEmpty()) append(" • Комбо: ${slotCombos.joinToString(", ")}")
                        if (sameBranchPeers.isEmpty() && slotCombos.isEmpty()) append(" • Одиночний вузол")
                    }
                }
            }
            is EvolutionFocusTarget.SelectedBranch -> {
                val matching = equipped.filter { it.category == focus.category }
                matching.forEach { highlightedSlots.add(it.slot) }
                val syn = computeBranchSynergies(player).firstOrNull { it.category == focus.category }
                val count = matching.size
                if (count == 0) {
                    "${syn?.title ?: focus.category.title}: 0/3 — оберіть мутації цієї гілки в списку"
                } else {
                    "${syn?.title ?: focus.category.title}: $count/3 слоти(ів) об'єднано в ланцюг"
                }
            }
            is EvolutionFocusTarget.SelectedMutation -> {
                val cand = focus.mutation
                highlightedSlots.add(cand.slot)
                val otherSlots = equipped.filter { it.slot != cand.slot }
                val existingInSlot = equipped.find { it.slot == cand.slot }
                val isSameUpgrade = existingInSlot != null &&
                    existingInSlot.category == cand.category &&
                    (existingInSlot.id == cand.id || existingInSlot.trait == cand.trait)

                var branchPeers = 0
                otherSlots.forEach { other ->
                    if (other.category == cand.category) {
                        branchPeers++
                        highlightedSlots.add(other.slot)
                        addUniqueLink(
                            SynergyLinkSpec(
                                id = "preview_branch_${cand.slot.name}_${other.slot.name}",
                                fromSlot = cand.slot,
                                toSlot = other.slot,
                                kind = SynergyLinkKind.BRANCH_RESONANCE,
                                state = SynergyLinkState.PREVIEW,
                                category = cand.category,
                                label = "+${cand.category.title.substringBefore(" ")}",
                                isFocused = true
                            )
                        )
                    }
                    val combo = findPairCombo(cand.trait, other.trait)
                    if (combo != null) {
                        highlightedSlots.add(other.slot)
                        previewComboTitles.add(combo.title)
                        addUniqueLink(
                            SynergyLinkSpec(
                                id = "preview_combo_${combo.id}_${cand.slot.name}_${other.slot.name}",
                                fromSlot = cand.slot,
                                toSlot = other.slot,
                                kind = SynergyLinkKind.TRAIT_COMBO,
                                state = SynergyLinkState.PREVIEW,
                                category = cand.category,
                                label = combo.title,
                                isFocused = true
                            )
                        )
                    }
                }

                // Replacement warning if replacing an existing organ breaks an active synergy or combo
                if (existingInSlot != null && !isSameUpgrade) {
                    otherSlots.filter {
                        it.category == existingInSlot.category || findPairCombo(existingInSlot.trait, it.trait) != null
                    }.forEach { impacted ->
                        conflictingSlots.add(impacted.slot)
                        conflictingSlots.add(cand.slot)
                        addUniqueLink(
                            SynergyLinkSpec(
                                id = "conflict_replace_${cand.slot.name}_${impacted.slot.name}",
                                fromSlot = cand.slot,
                                toSlot = impacted.slot,
                                kind = SynergyLinkKind.CONFLICT_WARNING,
                                state = SynergyLinkState.WARNING,
                                label = "Розрив зв'язку",
                                isFocused = true
                            )
                        )
                    }
                    if (conflictingSlots.isNotEmpty()) {
                        conflictAlerts.add("Заміна [${existingInSlot.name}] розірве чинну синергію!")
                    }
                }

                // Cross-branch friction warning against incompatible branch organs
                val opposing = otherSlots.filter { it.category != cand.category }
                if (opposing.isNotEmpty()) {
                    val distinctBranches = (otherSlots.map { it.category } + cand.category).distinct().size
                    val targetOpposing = opposing.first()
                    conflictingSlots.add(targetOpposing.slot)
                    addUniqueLink(
                        SynergyLinkSpec(
                            id = "conflict_branch_${cand.slot.name}_${targetOpposing.slot.name}",
                            fromSlot = cand.slot,
                            toSlot = targetOpposing.slot,
                            kind = SynergyLinkKind.CONFLICT_WARNING,
                            state = SynergyLinkState.WARNING,
                            label = if (distinctBranches >= 3) "Конфлікт 3 гілок" else "Тертя гілок",
                            isFocused = true
                        )
                    )
                    conflictAlerts.add(
                        if (distinctBranches >= 3) "3 різні гілки (-16% стабільності)" else "Тертя з гілкою [${targetOpposing.category.title.substringBefore(" ")}]"
                    )
                }

                buildString {
                    append("Фокус [${cand.name}] → ${cand.slot.title.substringBefore(" /")}")
                    if (branchPeers > 0) append(" • +$branchPeers гілка")
                    if (previewComboTitles.isNotEmpty()) append(" • Комбо: ${previewComboTitles.joinToString(", ")}")
                    if (branchPeers == 0 && previewComboTitles.isEmpty() && conflictAlerts.isEmpty()) {
                        append(" • Перший вузол гілки")
                    }
                }
            }
        }

        return SynergyGraphReport(
            links = links,
            highlightedSlots = highlightedSlots,
            conflictingSlots = conflictingSlots,
            activeComboTitles = activeComboTitles.toList(),
            previewComboTitles = previewComboTitles.toList(),
            conflictAlerts = conflictAlerts.toList(),
            focusSummary = focusSummary
        )
    }
}

data class FractureBranch(
    val points: List<Pair<Float, Float>>,
    val minSeverity: Float
)

object OverheatFractureCatalog {
    // 14 normalized perimeter & corner cracks keeping center [0.25..0.75] legible
    val screenPerimeterBranches: List<FractureBranch> = listOf(
        // Primary corner fissures (visible immediately below 20%)
        FractureBranch(listOf(0f to 0.06f, 0.07f to 0.09f, 0.11f to 0.15f, 0.18f to 0.18f), 0.15f),
        FractureBranch(listOf(1f to 0.07f, 0.92f to 0.10f, 0.88f to 0.16f, 0.81f to 0.19f), 0.15f),
        FractureBranch(listOf(0f to 0.93f, 0.06f to 0.89f, 0.12f to 0.84f, 0.17f to 0.79f), 0.15f),
        FractureBranch(listOf(1f to 0.92f, 0.93f to 0.88f, 0.88f to 0.82f, 0.82f to 0.78f), 0.15f),

        // Secondary edge fissures (activate < ~15%)
        FractureBranch(listOf(0.07f to 0.09f, 0.09f to 0.03f, 0.14f to 0.0f), 0.36f),
        FractureBranch(listOf(0.92f to 0.10f, 0.90f to 0.04f, 0.84f to 0.0f), 0.36f),
        FractureBranch(listOf(0f to 0.44f, 0.06f to 0.46f, 0.11f to 0.43f, 0.16f to 0.47f), 0.42f),
        FractureBranch(listOf(1f to 0.56f, 0.94f to 0.54f, 0.89f to 0.58f, 0.84f to 0.55f), 0.42f),
        FractureBranch(listOf(0.46f to 0f, 0.48f to 0.05f, 0.45f to 0.10f, 0.50f to 0.13f), 0.48f),

        // Deep molten forks (< ~8%)
        FractureBranch(listOf(0.11f to 0.15f, 0.08f to 0.22f, 0.13f to 0.27f, 0.19f to 0.30f), 0.62f),
        FractureBranch(listOf(0.88f to 0.16f, 0.91f to 0.23f, 0.86f to 0.28f, 0.80f to 0.31f), 0.62f),
        FractureBranch(listOf(0f to 0.72f, 0.07f to 0.70f, 0.12f to 0.74f, 0.19f to 0.71f), 0.70f),
        FractureBranch(listOf(1f to 0.74f, 0.93f to 0.72f, 0.87f to 0.76f, 0.81f to 0.73f), 0.70f),
        FractureBranch(listOf(0.52f to 1f, 0.50f to 0.94f, 0.54f to 0.89f, 0.49f to 0.85f), 0.76f)
    )

    fun activeScreenBranches(severity: Float): List<FractureBranch> {
        if (severity <= 0.01f) return emptyList()
        return screenPerimeterBranches.filter { severity >= it.minSeverity }
    }

    fun crackReachFraction(severity: Float): Float {
        if (severity <= 0.01f) return 0f
        return (0.35f + 0.65f * severity).coerceIn(0f, 1f)
    }

    fun slotFractureBranches(slot: MutationSlot): List<FractureBranch> = when (slot) {
        MutationSlot.HEAD -> listOf(
            FractureBranch(listOf(0f to 0.18f, 0.28f to 0.30f, 0.46f to 0.24f), 0.15f),
            FractureBranch(listOf(1f to 0.78f, 0.74f to 0.66f, 0.58f to 0.76f), 0.35f),
            FractureBranch(listOf(0.28f to 0.30f, 0.34f to 0.55f, 0.22f to 0.74f), 0.62f)
        )
        MutationSlot.ARMS -> listOf(
            FractureBranch(listOf(1f to 0.16f, 0.72f to 0.28f, 0.52f to 0.42f), 0.15f),
            FractureBranch(listOf(0f to 0.80f, 0.30f to 0.68f, 0.44f to 0.56f), 0.35f),
            FractureBranch(listOf(0.72f to 0.28f, 0.80f to 0.56f, 0.68f to 0.82f), 0.62f)
        )
        MutationSlot.TORSO -> listOf(
            FractureBranch(listOf(0.18f to 0f, 0.34f to 0.26f, 0.26f to 0.48f), 0.15f),
            FractureBranch(listOf(0.84f to 1f, 0.66f to 0.74f, 0.75f to 0.52f), 0.35f),
            FractureBranch(listOf(0.34f to 0.26f, 0.56f to 0.34f, 0.72f to 0.22f), 0.62f)
        )
        MutationSlot.LEGS -> listOf(
            FractureBranch(listOf(0f to 0.34f, 0.26f to 0.42f, 0.42f to 0.62f), 0.15f),
            FractureBranch(listOf(1f to 0.24f, 0.76f to 0.38f, 0.60f to 0.54f), 0.35f),
            FractureBranch(listOf(0.26f to 0.42f, 0.18f to 0.70f, 0.32f to 0.90f), 0.62f)
        )
        MutationSlot.CORE -> listOf(
            FractureBranch(listOf(0.82f to 0f, 0.68f to 0.28f, 0.50f to 0.40f), 0.15f),
            FractureBranch(listOf(0.14f to 1f, 0.32f to 0.72f, 0.46f to 0.58f), 0.35f),
            FractureBranch(listOf(0.68f to 0.28f, 0.84f to 0.52f, 0.72f to 0.78f), 0.62f)
        )
    }

    /**
     * Truncates a normalized polyline cleanly to `reachFraction` (0..1) of its total segments,
     * enabling progressive growth with overheat severity and smooth retraction on healing.
     */
    fun clippedPolyline(
        points: List<Pair<Float, Float>>,
        reachFraction: Float
    ): List<Pair<Float, Float>> {
        if (points.size < 2 || reachFraction <= 0.01f) return emptyList()
        if (reachFraction >= 0.999f) return points
        val segCount = points.size - 1
        val scaled = reachFraction.coerceIn(0f, 1f) * segCount
        val wholeSegs = scaled.toInt().coerceIn(0, segCount - 1)
        val frac = (scaled - wholeSegs).coerceIn(0f, 1f)

        val result = mutableListOf<Pair<Float, Float>>()
        for (i in 0..wholeSegs) {
            result.add(points[i])
        }
        val a = points[wholeSegs]
        val b = points[wholeSegs + 1]
        result.add(
            (a.first + (b.first - a.first) * frac) to (a.second + (b.second - a.second) * frac)
        )
        return result
    }
}
