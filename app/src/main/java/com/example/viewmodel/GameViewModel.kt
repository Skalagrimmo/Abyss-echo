package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.*
import com.example.model.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ScreenState {
    MAIN_MENU,
    DUNGEON,
    EVOLUTION_SCREEN,
    DILEMMA_POPUP,
    INVENTORY_SCREEN,
    CODEX_SCREEN,
    GAME_OVER
}

data class StoryRecord(
    val floor: Int,
    val title: String,
    val choiceMade: String,
    val consequence: String
)

data class GameUiState(
    val currentScreen: ScreenState = ScreenState.MAIN_MENU,
    val currentFloorNumber: Int = 1,
    val sectorTitle: String = "Затоплені Катакомби",
    val turnCount: Int = 0,
    val timePhase: TimePhase = TimePhase.TWILIGHT,
    val player: Player = Player(
        pos = GridPos(2, 2),
        currentHp = 90,
        maxHp = 90,
        armor = 2,
        sanity = 70
    ),
    val enemies: List<Enemy> = emptyList(),
    val activeProps: List<TacticalProp> = emptyList(),
    val validTargetCells: Set<GridPos> = emptySet(),
    val blastFxPositions: List<GridPos> = emptyList(),
    val targetEnemyId: String? = null,
    val selectedSkill: CombatSkill = SkillCatalog.strikeLight,
    val floatingFxList: List<FloatingFx> = emptyList(),
    val activeAttackFx: List<AttackVisualFx> = emptyList(),
    val activeExplosions: List<ExplosionVisualFx> = emptyList(),
    val activeMutationSurges: List<MutationSurgeFx> = emptyList(),
    val activeSlotPulse: SlotIntegrationPulseFx? = null,
    val activeEnemyAnims: List<EnemyAnimFx> = emptyList(),
    val activeBanner: MilestoneBanner? = null,
    val availableInventory: List<Item> = listOf(
        ItemCatalog.salve.copy(quantity = 2),
        ItemCatalog.torchOil.copy(quantity = 2),
        ItemCatalog.smellingSalts.copy(quantity = 1)
    ),
    val activeDilemma: MoralDilemma? = null,
    val pendingHarvest: DefeatedHarvest? = null,
    val storyChronicle: List<StoryRecord> = emptyList(),
    val factionReputations: Map<Faction, Int> = mapOf(
        Faction.IRON_FOUNDRY to 0,
        Faction.CHTHONIC_ASCETICS to 0,
        Faction.FORGOTTEN_REMNANTS to 0
    ),
    val isVictory: Boolean = false,
    val deathReason: String = "",
    val audioState: AudioUiState = AudioUiState(),
    val tacticalGrid: TacticalGridState = TacticalGridState(),
    val routePreview: RoutePreviewState = RoutePreviewState(),
    val targetForecast: TargetDamageForecast? = null
)

class GameViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(GameUiState())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    var currentDungeon: DungeonFloor? = null
        private set

    private var pendingReturnMutationSurge: Mutation? = null

    fun startNewGame(archetype: Archetype) {
        val player = Player(
            pos = GridPos(0, 0),
            currentHp = archetype.hp,
            maxHp = archetype.hp,
            armor = when (archetype) {
                Archetype.IRON_DESERTER -> 3
                Archetype.CHTHONIC_PENITENT -> 1
                Archetype.CHRONO_OUTCAST -> 0
            },
            sanity = archetype.sanity,
            scrap = archetype.scrap,
            biomass = archetype.biomass,
            archetype = archetype
        )

        player.knownSkills.add(SkillCatalog.strikeLight)
        player.knownSkills.add(SkillCatalog.strikeHeavy)
        player.knownSkills.add(SkillCatalog.throwTorch)

        when (archetype) {
            Archetype.IRON_DESERTER -> player.knownSkills.add(SkillCatalog.pistonSlam)
            Archetype.CHTHONIC_PENITENT -> player.knownSkills.add(SkillCatalog.siphonLash)
            Archetype.CHRONO_OUTCAST -> player.knownSkills.add(SkillCatalog.voidGaze)
        }

        loadFloor(1, player)
    }

    private fun loadFloor(floorNum: Int, playerOverride: Player? = null) {
        val floor = DungeonGenerator.generateFloor(floorNum)
        currentDungeon = floor

        val player = (playerOverride ?: _uiState.value.player).copy(
            pos = floor.playerStart,
            currentAp = 3
        )
        player.freeStepsRemaining = CombatEngine.computeTurnFreeStride(player)

        DungeonGenerator.calculateFov(floor.tiles, player.pos, player.fovRadius)
        val initialEnemy = floor.enemies.firstOrNull()
        val initialEnemyId = initialEnemy?.id
        val initialTargetPos = initialEnemy?.pos
        val initialSkill = _uiState.value.selectedSkill
        val initialGrid = CombatEngine.computeTacticalGrid(
            player = player,
            skill = initialSkill,
            tiles = floor.tiles,
            props = floor.props,
            enemies = floor.enemies,
            selectedTargetPos = initialTargetPos
        )
        val initialForecast = initialEnemy?.let {
            CombatEngine.computeAttackDamageForecast(
                player = player,
                enemy = it,
                skill = initialSkill,
                isInRange = initialGrid.attackCells.contains(it.pos),
                canAffordAp = initialGrid.canAffordSkill
            )
        }

        _uiState.update { current ->
            current.copy(
                currentScreen = ScreenState.DUNGEON,
                currentFloorNumber = floorNum,
                sectorTitle = floor.sectorName,
                player = player,
                enemies = floor.enemies,
                activeProps = floor.props.filter { !it.isDead },
                validTargetCells = initialGrid.attackCells,
                tacticalGrid = initialGrid,
                routePreview = RoutePreviewState(),
                targetEnemyId = initialEnemyId,
                targetForecast = initialForecast,
                activeDilemma = null,
                floatingFxList = emptyList(),
                activeBanner = MilestoneBanner(
                    text = floor.sectorName,
                    icon = "🏰",
                    colorHex = 0xFFF59E0B
                )
            )
        }

        SoundSynthesizer.playEldritchDrone()
        syncDynamicAudio()
    }

    private fun refreshTacticalGrid(playerPos: GridPos? = null) {
        val dungeon = currentDungeon ?: return
        val currentState = _uiState.value
        val player = currentState.player.let { if (playerPos != null && it.pos != playerPos) it.copy(pos = playerPos) else it }
        val skill = currentState.selectedSkill
        val aliveEnemies = dungeon.enemies.filter { !it.isDead }
        val selectedEnemy = aliveEnemies.find { it.id == currentState.targetEnemyId } ?: aliveEnemies.firstOrNull()
        val grid = CombatEngine.computeTacticalGrid(
            player = player,
            skill = skill,
            tiles = dungeon.tiles,
            props = dungeon.props,
            enemies = aliveEnemies,
            selectedTargetPos = selectedEnemy?.pos
        )
        val forecast = selectedEnemy?.let {
            CombatEngine.computeAttackDamageForecast(
                player = player,
                enemy = it,
                skill = skill,
                isInRange = grid.attackCells.contains(it.pos),
                canAffordAp = grid.canAffordSkill
            )
        }
        _uiState.update { current ->
            val currentPreview = current.routePreview
            val validPreview = if (currentPreview.targetPos != null && grid.moveCosts.containsKey(currentPreview.targetPos)) {
                currentPreview
            } else {
                RoutePreviewState()
            }
            current.copy(
                activeProps = dungeon.props.filter { !it.isDead },
                validTargetCells = grid.attackCells,
                tacticalGrid = grid,
                routePreview = validPreview,
                targetForecast = forecast,
                enemies = aliveEnemies
            )
        }
        syncDynamicAudio()
    }

    fun clearRoutePreview() {
        if (_uiState.value.routePreview.targetPos != null) {
            _uiState.update { it.copy(routePreview = RoutePreviewState()) }
        }
    }

    fun moveAlongRoute(path: List<GridPos>) {
        if (path.isEmpty()) return
        clearRoutePreview()
        for (stepPos in path) {
            val currentP = _uiState.value.player
            if (currentP.isDead || _uiState.value.currentScreen != ScreenState.DUNGEON) break
            val dx = stepPos.x - currentP.pos.x
            val dy = stepPos.y - currentP.pos.y
            if (kotlin.math.abs(dx) > 1 || kotlin.math.abs(dy) > 1) break
            val prevFloor = _uiState.value.currentFloorNumber
            val shouldContinue = executeSingleMoveStep(dx, dy)
            if (!shouldContinue || _uiState.value.currentFloorNumber != prevFloor) break
        }
    }

    fun movePlayer(deltaX: Int, deltaY: Int) {
        clearRoutePreview()
        executeSingleMoveStep(deltaX, deltaY)
    }

    private fun executeSingleMoveStep(deltaX: Int, deltaY: Int): Boolean {
        val dungeon = currentDungeon ?: return false
        val currentP = _uiState.value.player
        if (currentP.isDead) return false

        if (currentP.hasStatus(StatusEffectType.STUNNED)) {
            triggerBanner("Ви оглушені і не можете рухатись!", "💫", 0xFFEF4444)
            return false
        }

        val targetPos = GridPos(currentP.pos.x + deltaX, currentP.pos.y + deltaY)
        val width = dungeon.tiles.size
        val height = dungeon.tiles[0].size

        if (targetPos.x !in 0 until width || targetPos.y !in 0 until height) return false

        // If enemy at target cell -> attack
        val enemyAtTarget = dungeon.enemies.find { it.pos == targetPos && !it.isDead }
        if (enemyAtTarget != null) {
            executeAttack(enemyAtTarget, targetPos, _uiState.value.selectedSkill)
            return false
        }

        // If blocking prop at target cell (barrel/crate) -> attack or alert
        val propAtTarget = dungeon.props.find { !it.isDead && it.pos == targetPos }
        if (propAtTarget != null && propAtTarget.type.blocksMovement) {
            executeAttack(null, targetPos, _uiState.value.selectedSkill)
            return false
        }

        val tile = dungeon.tiles[targetPos.x][targetPos.y]
        if (tile.type == TileType.CHTHONIC_ALTAR || tile.type == TileType.RELIC_CHEST || tile.type == TileType.SMELTER_FORGE) {
            interactWithSpecialTile(targetPos, tile)
            return false
        }
        if (!tile.isWalkable) return false

        val baseStepAp = if (currentP.freeStepsRemaining > 0) 0 else 1
        val extraAp = CombatEngine.tileMoveExtraAp(currentP, tile)
        val totalStepCost = baseStepAp + extraAp

        if (currentP.currentAp < totalStepCost) {
            triggerBanner("Немає ОД! Завершіть хід", "⏳", 0xFFEF4444)
            return false
        }

        if (currentP.freeStepsRemaining > 0) {
            currentP.freeStepsRemaining--
            currentP.currentAp = (currentP.currentAp - extraAp).coerceAtLeast(0)
        } else {
            currentP.currentAp = (currentP.currentAp - totalStepCost).coerceAtLeast(0)
        }

        currentP.pos = targetPos
        currentP.torchTurns = (currentP.torchTurns - 1).coerceAtLeast(0)

        SoundSynthesizer.playStep()

        var interrupted = false
        // Trap interaction (Spikes or Steam Vent)
        if (propAtTarget != null && !propAtTarget.type.blocksMovement) {
            when (propAtTarget.type) {
                TacticalPropType.SPIKE_PLATE -> {
                    currentP.currentHp = (currentP.currentHp - 6).coerceAtLeast(1)
                    currentP.statuses.add(StatusEffect(StatusEffectType.BLEEDING, 2))
                    addFloatingFx(targetPos.x, targetPos.y, "-6 ⚙️ ШИПИ!", 0xFFEF4444)
                    SoundSynthesizer.playStrike()
                    interrupted = true
                }
                TacticalPropType.STEAM_PRESSURE_VENT -> {
                    currentP.currentHp = (currentP.currentHp - 4).coerceAtLeast(1)
                    currentP.statuses.add(StatusEffect(StatusEffectType.BURNING, 2))
                    addFloatingFx(targetPos.x, targetPos.y, "-4 ♨️ ПАРА!", 0xFFF59E0B)
                    SoundSynthesizer.playHeavySlam()
                    interrupted = true
                }
                else -> {}
            }
        }

        // Loot handling
        if (tile.scrapLoot > 0 || tile.biomassLoot > 0) {
            currentP.scrap += tile.scrapLoot
            currentP.biomass += tile.biomassLoot
            addFloatingFx(
                gridX = targetPos.x,
                gridY = targetPos.y,
                text = "+${tile.scrapLoot} ⚙️  +${tile.biomassLoot} 🧬",
                colorHex = 0xFFF59E0B
            )
            tile.scrapLoot = 0
            tile.biomassLoot = 0
        }

        if (tile.essenceLoot > 0) {
            val found = tile.essenceLoot
            currentP.essence += found
            tile.essenceLoot = 0
            SoundSynthesizer.playMutationChime()
            addFloatingFx(
                gridX = targetPos.x,
                gridY = targetPos.y,
                text = "+$found ✦ Есенція",
                colorHex = 0xFF06B6D4
            )
            triggerBanner("Знайдено кристал: +$found ✦ Есенції", "✦", 0xFF06B6D4)
            interrupted = true
        }

        // Elevator exit
        if (tile.type == TileType.ELEVATOR_EXIT) {
            val nextFloor = _uiState.value.currentFloorNumber + 1
            if (nextFloor > 3) {
                _uiState.update { it.copy(currentScreen = ScreenState.GAME_OVER, isVictory = true) }
                syncDynamicAudio()
                return false
            } else {
                loadFloor(nextFloor)
                return false
            }
        }

        // Moral dilemma chance
        if (dungeon.pendingDilemma != null && Math.random() < 0.09) {
            val dilemma = dungeon.pendingDilemma
            dungeon.pendingDilemma = null
            _uiState.update { it.copy(activeDilemma = dilemma, currentScreen = ScreenState.DILEMMA_POPUP) }
            SoundSynthesizer.playEldritchDrone()
            interrupted = true
        }

        DungeonGenerator.calculateFov(dungeon.tiles, currentP.pos, currentP.fovRadius)
        tickTimeAndEntropy()

        _uiState.update { it.copy(player = currentP.copy()) }
        refreshTacticalGrid(currentP.pos)
        return !interrupted
    }

    fun selectSkill(skill: CombatSkill) {
        val skillChanged = _uiState.value.selectedSkill.id != skill.id
        _uiState.update { it.copy(selectedSkill = skill, routePreview = RoutePreviewState()) }
        refreshTacticalGrid()
        if (skillChanged) {
            SoundSynthesizer.playUiClick()
        }
    }

    fun selectEnemyTarget(enemyId: String, playClick: Boolean = true) {
        val targetChanged = _uiState.value.targetEnemyId != enemyId
        _uiState.update { it.copy(targetEnemyId = enemyId) }
        refreshTacticalGrid()
        if (playClick && targetChanged) {
            SoundSynthesizer.playUiClick()
        }
    }

    fun handleTileClick(pos: GridPos) {
        val dungeon = currentDungeon ?: return
        val state = _uiState.value
        val player = state.player
        if (player.isDead) return

        if (pos == player.pos) {
            clearRoutePreview()
            return
        }

        val enemyAtPos = dungeon.enemies.find { !it.isDead && it.pos == pos }
        val propAtPos = dungeon.props.find { !it.isDead && it.pos == pos }
        val currentSkill = state.selectedSkill
        val validTargets = state.validTargetCells

        // Direct tap on an enemy or blocking prop within tactical attack range executes attack immediately
        if (validTargets.contains(pos)) {
            if (enemyAtPos != null) {
                clearRoutePreview()
                selectEnemyTarget(enemyAtPos.id, playClick = false)
                executeAttack(enemyAtPos, pos, currentSkill)
                return
            } else if (propAtPos != null && propAtPos.type.blocksMovement) {
                clearRoutePreview()
                executeAttack(null, pos, currentSkill)
                return
            }
        }

        // Interactive procedural shrines, relic chests, and forges
        if (pos.x in dungeon.tiles.indices && pos.y in dungeon.tiles[0].indices) {
            val tappedTile = dungeon.tiles[pos.x][pos.y]
            if (tappedTile.type == TileType.CHTHONIC_ALTAR ||
                tappedTile.type == TileType.RELIC_CHEST ||
                tappedTile.type == TileType.SMELTER_FORGE
            ) {
                clearRoutePreview()
                if (player.pos.chebyshevDistance(pos) <= 1) {
                    interactWithSpecialTile(pos, tappedTile)
                } else if (tappedTile.isDiscovered) {
                    SoundSynthesizer.playUiClick()
                    triggerBanner("Підійдіть ближче, щоб дослідити: ${tappedTile.type.displayName}", "✦", 0xFF06B6D4)
                }
                return
            }
        }

        // Two-tap tactical grid movement: 1st tap previews path + AP cost, 2nd tap executes step-by-step
        val grid = state.tacticalGrid
        val pathToCell = grid.movePaths[pos]
        val costToCell = grid.moveCosts[pos]
        if (pathToCell != null && costToCell != null) {
            if (state.routePreview.targetPos == pos) {
                moveAlongRoute(pathToCell)
            } else {
                val crossesHazard = pathToCell.any { grid.hazardMoveCells.contains(it) }
                val endsInThreat = grid.enemyThreatCells.contains(pos)
                _uiState.update {
                    it.copy(
                        routePreview = RoutePreviewState(
                            targetPos = pos,
                            path = pathToCell,
                            apCost = costToCell,
                            crossesHazard = crossesHazard,
                            endsInThreatZone = endsInThreat
                        )
                    )
                }
                SoundSynthesizer.playUiClick()
            }
            return
        }

        // AoE on non-walkable/outside-move cell within valid attack range
        if (validTargets.contains(pos) && currentSkill.isAreaEffect) {
            clearRoutePreview()
            executeAttack(null, pos, currentSkill)
            return
        }

        // Clicking an enemy outside current skill range selects it and updates target/threat reticle
        if (enemyAtPos != null) {
            clearRoutePreview()
            selectEnemyTarget(enemyAtPos.id)
            return
        }

        clearRoutePreview()
    }

    private fun interactWithSpecialTile(pos: GridPos, tile: Tile) {
        val dungeon = currentDungeon ?: return
        val player = _uiState.value.player
        if (tile.isSpecialLooted) {
            SoundSynthesizer.playUiClick()
            triggerBanner("${tile.type.displayName} вже вичерпано.", "🕯️", 0xFF94A3B8)
            return
        }

        tile.isSpecialLooted = true
        when (tile.type) {
            TileType.CHTHONIC_ALTAR -> {
                player.essence += 3
                player.corruption = (player.corruption + 3).coerceIn(0, player.maxCorruption)
                SoundSynthesizer.playMutationChime()
                addFloatingFx(pos.x, pos.y, "+3 ✦ Есенція", 0xFF06B6D4)
                triggerBanner("Хтонічний вівтар: +3 ✦ Есенції (+3% Спотв.)", "⛧", 0xFFA855F7)
            }
            TileType.RELIC_CHEST -> {
                player.essence += 2
                player.scrap += 10
                player.biomass += 8
                SoundSynthesizer.playMutationChime()
                addFloatingFx(pos.x, pos.y, "+2 ✦  +10 ⚙️", 0xFF06B6D4)
                triggerBanner("Іржава скриня: +2 ✦ Есенції, +10 ⚙️, +8 🧬", "🗝️", 0xFFF59E0B)
            }
            TileType.SMELTER_FORGE -> {
                player.essence += 1
                player.scrap += 12
                SoundSynthesizer.playHeavySlam()
                addFloatingFx(pos.x, pos.y, "+1 ✦  +12 ⚙️", 0xFFF59E0B)
                triggerBanner("Плавильна піч: +1 ✦ Есенції та +12 ⚙️ Брухту", "⚒️", 0xFFF59E0B)
            }
            else -> {}
        }

        _uiState.update { it.copy(player = player.copy()) }
        refreshTacticalGrid(player.pos)
    }

    fun attackEnemy(enemy: Enemy, skill: CombatSkill) {
        executeAttack(enemy, enemy.pos, skill)
    }

    fun attackCell(targetPos: GridPos, skill: CombatSkill) {
        val dungeon = currentDungeon ?: return
        val enemy = dungeon.enemies.find { !it.isDead && it.pos == targetPos }
        executeAttack(enemy, targetPos, skill)
    }

    fun executeAttack(enemy: Enemy?, targetPos: GridPos, skill: CombatSkill) {
        val dungeon = currentDungeon ?: return
        val player = _uiState.value.player
        if (player.isDead) return

        if (player.currentAp < skill.apCost) {
            triggerBanner("Потрібно ${skill.apCost} ОД!", "⚠️", 0xFFEF4444)
            return
        }

        val validTargets = CombatEngine.getValidTargetCells(player.pos, skill, dungeon.tiles, dungeon.props)
        if (!validTargets.contains(targetPos)) {
            val dist = player.pos.chebyshevDistance(targetPos)
            if (dist > skill.range) {
                triggerBanner("Поза досяжністю (${skill.range})", "🎯", 0xFF94A3B8)
            } else {
                triggerBanner("Немає прямої видимості!", "🚫", 0xFFEF4444)
            }
            return
        }

        val result = CombatEngine.executePlayerAttack(
            player = player,
            enemy = enemy,
            targetPos = targetPos,
            skill = skill,
            tiles = dungeon.tiles,
            props = dungeon.props,
            enemies = dungeon.enemies
        )

        // Visual damage popup
        if (enemy != null && result.damageDealt > 0) {
            addFloatingFx(
                gridX = enemy.pos.x,
                gridY = enemy.pos.y,
                text = if (result.isCritical) "💥 -${result.damageDealt}" else "-${result.damageDealt}",
                colorHex = if (result.isCritical) 0xFFF59E0B else 0xFFDC2626,
                isCrit = result.isCritical
            )
        }

        // Trigger attack animation
        if (result.attackFx != null) {
            addAttackFx(result.attackFx)
        }
        for (enemyFx in result.enemyAnimFxList) {
            addEnemyAnimFx(enemyFx)
        }

        // Explosions FX and sounds
        if (result.explosionHits.isNotEmpty()) {
            SoundSynthesizer.playHeavySlam()
            for (exp in result.explosionFxList) {
                addExplosionFx(exp)
            }
            for (hitPos in result.explosionHits) {
                addFloatingFx(
                    gridX = hitPos.x,
                    gridY = hitPos.y,
                    text = "💥 БАБАХ!",
                    colorHex = 0xFFF59E0B,
                    isCrit = true
                )
            }
        }

        // Heal popup
        if (result.playerHealed > 0) {
            addFloatingFx(
                gridX = player.pos.x,
                gridY = player.pos.y,
                text = "+${result.playerHealed} ❤️",
                colorHex = 0xFF22C55E
            )
        }

        if (skill.id == SkillCatalog.strikeHeavy.id || skill.id == SkillCatalog.pistonSlam.id || result.explosionHits.isNotEmpty()) {
            SoundSynthesizer.playHeavySlam()
        } else {
            SoundSynthesizer.playStrike()
        }

        if (result.enemyDied && enemy != null) {
            addFloatingFx(
                gridX = enemy.pos.x,
                gridY = enemy.pos.y,
                text = "💀 ЗНИЩЕНО",
                colorHex = 0xFFA855F7
            )
            val harvest = HarvestCatalog.generateHarvestFor(enemy.archetype)
            _uiState.update { it.copy(pendingHarvest = harvest) }
            SoundSynthesizer.playMutationChime()
        }
        if (result.essenceGained > 0) {
            addFloatingFx(
                gridX = targetPos.x,
                gridY = targetPos.y,
                text = "+${result.essenceGained} ✦ Есенція",
                colorHex = 0xFF06B6D4
            )
        }

        if (player.isDead) {
            _uiState.update { it.copy(currentScreen = ScreenState.GAME_OVER, deathReason = "Загибель у бою") }
            syncDynamicAudio()
            return
        }

        _uiState.update { current ->
            current.copy(
                player = player.copy(),
                enemies = dungeon.enemies.filter { !it.isDead },
                activeProps = dungeon.props.filter { !it.isDead },
                blastFxPositions = result.explosionHits
            )
        }
        refreshTacticalGrid(player.pos)
    }

    fun applyHarvestMutation(option: HarvestMutationOption) {
        val harvest = _uiState.value.pendingHarvest
        val player = _uiState.value.player
        val wasOverheated = EvolutionEngine.isOverheated(player)

        if (option.isResourceSalvage) {
            player.corruption = (player.corruption + option.corruptionDelta).coerceIn(0, player.maxCorruption)
            player.sanity = (player.sanity + option.sanityDelta).coerceIn(0, player.maxSanity)
            player.currentHp = (player.currentHp + option.healHp).coerceAtMost(player.maxHp)
            player.scrap += option.bonusScrap
            player.biomass += option.bonusBiomass
            player.essence += option.bonusEssence

            SoundSynthesizer.playMutationChime()
            if (!wasOverheated && EvolutionEngine.isOverheated(player)) {
                SoundSynthesizer.playOverheatPulse()
            }
            val essenceNote = if (option.bonusEssence > 0) " (+${option.bonusEssence} ✦)" else ""
            triggerBanner("Перероблено: ${option.title}$essenceNote", "⚗️", 0xFF22C55E)
            _uiState.update { current ->
                current.copy(
                    player = player.copy(),
                    pendingHarvest = null
                )
            }
            syncDynamicAudio()
            return
        }

        val mut = if (harvest != null) {
            EvolutionEngine.convertHarvestOptionToMutation(harvest, option)
        } else {
            Mutation(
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
                trait = option.trait
            )
        }

        val outcome = EvolutionEngine.integrateMutation(player, mut, deductCosts = false)
        if (!outcome.success) {
            // Slot already at Rank III: automatically salvage resources instead of losing trophy
            player.biomass += 10
            player.scrap += 6
            triggerBanner("Слот III рангу — утилізовано (+10 біо / +6 брухту)", "♻️", 0xFFF59E0B)
        } else {
            player.sanity = (player.sanity + option.sanityDelta).coerceIn(0, player.maxSanity)
            player.currentHp = (player.currentHp + option.healHp).coerceAtMost(player.maxHp)
            player.scrap += option.bonusScrap
            player.biomass += option.bonusBiomass

            val bannerText = if (outcome.unlockedSynergyTitle != null) {
                "${outcome.message} • Синергія: ${outcome.unlockedSynergyTitle}"
            } else {
                outcome.message
            }
            triggerBanner(bannerText, "🧬", branchColorHex(mut.category))
            emitOrganIntegrationFx(
                mutation = outcome.resultingMutation ?: mut,
                isUpgrade = outcome.actionType == EvolutionActionType.UPGRADED_RANK
            )
        }

        SoundSynthesizer.playMutationChime()
        if (outcome.success) {
            if (!wasOverheated && EvolutionEngine.isOverheated(player)) {
                SoundSynthesizer.playOverheatPulse()
            } else if (wasOverheated) {
                val sinOutcome = EvolutionEngine.recordOverheatOverload(player, _uiState.value.turnCount)
                if (sinOutcome.engravedSin != null) {
                    SoundSynthesizer.playOverheatPulse()
                    addFloatingFx(player.pos.x, player.pos.y, "⛧ ${sinOutcome.engravedSin.type.title}", 0xFFA855F7)
                    sinOutcome.message?.let { triggerBanner(it, "⛧", 0xFFDC2626) }
                }
            }
        }
        _uiState.update { current ->
            current.copy(
                player = player.copy(),
                pendingHarvest = null
            )
        }
        syncDynamicAudio()
    }

    fun storeHarvestOrganInBioBank(option: HarvestMutationOption) {
        val harvest = _uiState.value.pendingHarvest ?: return
        if (option.isResourceSalvage) {
            applyHarvestMutation(option)
            return
        }
        val player = _uiState.value.player
        val stored = EvolutionEngine.storeHarvestedOrganInBioBank(player, harvest, option)
        SoundSynthesizer.playMutationChime()
        triggerBanner("У Біо-банк: ${stored.name}", "🧫", 0xFF06B6D4)

        _uiState.update { current ->
            current.copy(
                player = player.copy(),
                pendingHarvest = null
            )
        }
    }

    fun integrateBioBankOrgan(organId: String) {
        val player = _uiState.value.player
        val wasOverheated = EvolutionEngine.isOverheated(player)
        val outcome = EvolutionEngine.integrateBioBankOrgan(player, organId)
        if (outcome.success) {
            SoundSynthesizer.playMutationChime()
            if (!wasOverheated && EvolutionEngine.isOverheated(player)) {
                SoundSynthesizer.playOverheatPulse()
            }
            val resulting = outcome.resultingMutation
            val text = if (outcome.unlockedSynergyTitle != null) {
                "${outcome.message} • ${outcome.unlockedSynergyTitle}"
            } else {
                outcome.message
            }
            triggerBanner(text, "🧬", branchColorHex(resulting?.category ?: MutationCategory.CHTHONIC_FLESH))
            if (resulting != null) {
                emitOrganIntegrationFx(
                    mutation = resulting,
                    isUpgrade = outcome.actionType == EvolutionActionType.UPGRADED_RANK
                )
            }
            if (wasOverheated) {
                val sinOutcome = EvolutionEngine.recordOverheatOverload(player, _uiState.value.turnCount)
                if (sinOutcome.engravedSin != null) {
                    SoundSynthesizer.playOverheatPulse()
                    addFloatingFx(player.pos.x, player.pos.y, "⛧ ${sinOutcome.engravedSin.type.title}", 0xFFA855F7)
                    sinOutcome.message?.let { triggerBanner(it, "⛧", 0xFFDC2626) }
                }
            }
        } else {
            triggerBanner(outcome.message, "⚠️", 0xFFF59E0B)
        }
        _uiState.update { it.copy(player = player.copy()) }
        syncDynamicAudio()
    }

    fun salvageBioBankOrgan(organId: String) {
        val player = _uiState.value.player
        val prevEssence = player.essence
        val (bio, scrap) = EvolutionEngine.salvageBioBankOrgan(player, organId)
        val essenceGain = (player.essence - prevEssence).coerceAtLeast(0)
        if (bio > 0 || scrap > 0 || essenceGain > 0) {
            SoundSynthesizer.playStrike()
            val essenceNote = if (essenceGain > 0) ", +$essenceGain есенції" else ""
            triggerBanner("Утилізація: +$bio біомаси, +$scrap брухту$essenceNote", "♻️", 0xFF22C55E)
        }
        _uiState.update { it.copy(player = player.copy()) }
    }

    fun removeSlotMutation(slot: MutationSlot) {
        val player = _uiState.value.player
        val (bio, scrap) = EvolutionEngine.removeEquippedMutation(player, slot)
        if (bio > 0 || scrap > 0) {
            SoundSynthesizer.playStrike()
            triggerBanner("Вилучено слот [${slot.title}]: +$bio біо / +$scrap брухту", "🔬", 0xFF94A3B8)
        }
        _uiState.update { it.copy(player = player.copy()) }
        syncDynamicAudio()
    }

    fun stabilizeMutations() {
        val player = _uiState.value.player
        val outcome = EvolutionEngine.stabilizeMutations(player)
        if (outcome.success) {
            SoundSynthesizer.playUiClick()
            SoundSynthesizer.playMutationChime()
            triggerBanner(outcome.message, "🩺", 0xFF22C55E)
            _uiState.update { it.copy(player = player.copy()) }
            syncDynamicAudio()
        } else {
            triggerBanner(outcome.message, "⚠️", 0xFFF59E0B)
        }
    }

    fun purifySin(sinType: EvolutionSinType) {
        val player = _uiState.value.player
        val outcome = EvolutionEngine.purifySin(player, sinType)
        if (outcome.success) {
            SoundSynthesizer.playUiClick()
            SoundSynthesizer.playMutationChime()
            triggerBanner(outcome.message, "🕯️", 0xFF06B6D4)
            _uiState.update { it.copy(player = player.copy()) }
            syncDynamicAudio()
        } else {
            triggerBanner(outcome.message, "⚠️", 0xFFF59E0B)
        }
    }

    fun dismissHarvest() {
        _uiState.update { it.copy(pendingHarvest = null) }
    }

    fun endTurn() {
        val dungeon = currentDungeon ?: return
        val player = _uiState.value.player
        if (player.isDead) return

        // Process enemy turns cleanly with props blocking
        for (enemy in dungeon.enemies.filter { !it.isDead }) {
            val result = CombatEngine.processEnemyTurn(enemy, player, dungeon.tiles, dungeon.props)
            if (result.attackFx != null) {
                addAttackFx(result.attackFx)
            }
            if (result.enemyAnimFx != null) {
                addEnemyAnimFx(result.enemyAnimFx)
            }
            if (result.damageDealtToPlayer > 0) {
                addFloatingFx(
                    gridX = player.pos.x,
                    gridY = player.pos.y,
                    text = "-${result.damageDealtToPlayer} ❤️",
                    colorHex = 0xFFDC2626
                )
            }
            if (result.enemyDiedFromThorns) {
                val harvest = HarvestCatalog.generateHarvestFor(enemy.archetype)
                _uiState.update { it.copy(pendingHarvest = harvest) }
                SoundSynthesizer.playMutationChime()
            }
            if (result.essenceGained > 0) {
                addFloatingFx(
                    gridX = enemy.pos.x,
                    gridY = enemy.pos.y,
                    text = "+${result.essenceGained} ✦ Есенція",
                    colorHex = 0xFF06B6D4
                )
            }
        }

        CombatEngine.tickStatusesAndEnvironment(player, dungeon.enemies, dungeon.tiles, dungeon.props)

        var apRestored = player.maxAp
        val clockworkRank = EvolutionEngine.getTraitRank(player, EvolutionTrait.CLOCKWORK_AP)
        val steelApex = EvolutionEngine.isApexSynergyActive(player, MutationCategory.IRON_CYBERNETICS)
        if (clockworkRank >= 3) {
            apRestored++
        } else if ((clockworkRank > 0 || steelApex) && _uiState.value.turnCount % 2 == 0) {
            apRestored++
        }
        player.currentAp = apRestored
        player.freeStepsRemaining = CombatEngine.computeTurnFreeStride(player)

        // Trigger biomechanical mutation surge effect for turn
        if (player.activeMutations.isNotEmpty()) {
            val turn = _uiState.value.turnCount + 1
            val activeMut = player.activeMutations[turn % player.activeMutations.size]
            val glyph = when (activeMut.slot) {
                MutationSlot.HEAD -> "👁️"
                MutationSlot.ARMS -> "⚔️"
                MutationSlot.TORSO -> "🛡️"
                MutationSlot.LEGS -> "⚡"
                MutationSlot.CORE -> "🧬"
            }
            val color = when (activeMut.slot) {
                MutationSlot.CORE -> 0xFF8B5CF6
                MutationSlot.ARMS -> 0xFFEF4444
                MutationSlot.TORSO -> 0xFFF59E0B
                MutationSlot.HEAD -> 0xFF06B6D4
                MutationSlot.LEGS -> 0xFF10B981
            }
            addMutationSurgeFx(
                MutationSurgeFx(
                    playerPos = player.pos,
                    mutationName = activeMut.name,
                    runeGlyph = glyph,
                    colorHex = color
                )
            )
        }

        tickTimeAndEntropy()

        val instabilityEffect = EvolutionEngine.applyInstabilityTurnEffects(player)
        if (instabilityEffect.hpLost > 0 || instabilityEffect.sanityLost > 0) {
            val fxColor = if (instabilityEffect.tier == StabilityTier.COLLAPSE) 0xFFDC2626 else 0xFFF59E0B
            val fxText = buildString {
                if (instabilityEffect.hpLost > 0) append("-${instabilityEffect.hpLost} ❤️ ")
                if (instabilityEffect.sanityLost > 0) append("-${instabilityEffect.sanityLost} 🧠")
            }.trim()
            addFloatingFx(player.pos.x, player.pos.y, fxText, fxColor)
            instabilityEffect.message?.let { triggerBanner(it, "☣️", fxColor) }
        }

        val sinOutcome = EvolutionEngine.progressOverheatSinsOnTurn(player, _uiState.value.turnCount + 1)
        if (sinOutcome.engravedSin != null) {
            SoundSynthesizer.playOverheatPulse()
            addFloatingFx(player.pos.x, player.pos.y, "⛧ ${sinOutcome.engravedSin.type.title}", 0xFFA855F7)
            sinOutcome.message?.let { triggerBanner(it, "⛧", 0xFFDC2626) }
        }

        if (player.isDead) {
            _uiState.update { it.copy(currentScreen = ScreenState.GAME_OVER, deathReason = "Знекровлення у надрах") }
            syncDynamicAudio()
            return
        }

        _uiState.update { current ->
            current.copy(
                turnCount = current.turnCount + 1,
                player = player.copy(),
                enemies = dungeon.enemies.filter { !it.isDead },
                activeProps = dungeon.props.filter { !it.isDead },
                routePreview = RoutePreviewState()
            )
        }
        refreshTacticalGrid(player.pos)
    }

    private fun tickTimeAndEntropy() {
        val turns = _uiState.value.turnCount + 1
        val newPhase = when {
            turns > 90 -> TimePhase.AWAKENING_OF_GOD
            turns > 60 -> TimePhase.HOUR_OF_WHISPERS
            turns > 30 -> TimePhase.DEEPENING_GLOOM
            else -> TimePhase.TWILIGHT
        }

        val player = _uiState.value.player
        if (newPhase != _uiState.value.timePhase) {
            triggerBanner("Фаза: ${newPhase.title}", "⏱️", 0xFFA855F7)
        }

        if (newPhase == TimePhase.HOUR_OF_WHISPERS && turns % 15 == 0) {
            player.sanity = (player.sanity - 3).coerceAtLeast(0)
            addFloatingFx(player.pos.x, player.pos.y, "-3 🧠", 0xFF38BDF8)
        }
        if (player.torchTurns <= 0 && turns % 5 == 0) {
            player.sanity = (player.sanity - 2).coerceAtLeast(0)
            addFloatingFx(player.pos.x, player.pos.y, "Темрява! -2 🧠", 0xFF38BDF8)
        }

        _uiState.update { it.copy(turnCount = turns, timePhase = newPhase) }
    }

    fun chooseDilemmaOption(choice: DilemmaChoice) {
        val player = _uiState.value.player
        val activeD = _uiState.value.activeDilemma ?: return

        player.currentHp = (player.currentHp + choice.hpChange).coerceIn(1, player.maxHp)
        player.sanity = (player.sanity + choice.sanityChange).coerceIn(0, player.maxSanity)
        player.corruption = (player.corruption + choice.corruptionChange).coerceIn(0, player.maxCorruption)
        player.scrap = (player.scrap + choice.scrapChange).coerceAtLeast(0)
        player.biomass = (player.biomass + choice.biomassChange).coerceAtLeast(0)
        player.essence = (player.essence + choice.essenceChange).coerceAtLeast(0)

        if (choice.rewardMutationId != null) {
            val mut = MutationCatalog.allMutations.find { it.id == choice.rewardMutationId }
            if (mut != null) {
                acquireMutation(mut, deductCosts = false)
            }
        }

        val currentFactions = _uiState.value.factionReputations.toMutableMap()
        if (choice.factionAffected != null) {
            val curr = currentFactions[choice.factionAffected] ?: 0
            currentFactions[choice.factionAffected] = curr + choice.factionReputationChange
        }

        val record = StoryRecord(
            floor = _uiState.value.currentFloorNumber,
            title = activeD.title,
            choiceMade = choice.title,
            consequence = choice.consequenceStory
        )

        triggerBanner("Рішення: ${choice.title}", "⚖️", 0xFFF59E0B)

        _uiState.update { current ->
            current.copy(
                currentScreen = ScreenState.DUNGEON,
                activeDilemma = null,
                player = player.copy(),
                factionReputations = currentFactions,
                storyChronicle = current.storyChronicle + record
            )
        }
        syncDynamicAudio()
    }

    fun acquireMutation(mutation: Mutation, deductCosts: Boolean = true) {
        val player = _uiState.value.player
        val wasOverheated = EvolutionEngine.isOverheated(player)
        val outcome = EvolutionEngine.integrateMutation(player, mutation, deductCosts = deductCosts)
        if (outcome.success) {
            SoundSynthesizer.playMutationChime()
            if (!wasOverheated && EvolutionEngine.isOverheated(player)) {
                SoundSynthesizer.playOverheatPulse()
            }
            val resulting = outcome.resultingMutation ?: mutation
            val text = if (outcome.unlockedSynergyTitle != null) {
                "${outcome.message} • ${outcome.unlockedSynergyTitle}"
            } else {
                outcome.message
            }
            triggerBanner(text, "🧬", branchColorHex(resulting.category))
            emitOrganIntegrationFx(
                mutation = resulting,
                isUpgrade = outcome.actionType == EvolutionActionType.UPGRADED_RANK
            )
            if (wasOverheated) {
                val sinOutcome = EvolutionEngine.recordOverheatOverload(player, _uiState.value.turnCount)
                if (sinOutcome.engravedSin != null) {
                    SoundSynthesizer.playOverheatPulse()
                    addFloatingFx(player.pos.x, player.pos.y, "⛧ ${sinOutcome.engravedSin.type.title}", 0xFFA855F7)
                    sinOutcome.message?.let { triggerBanner(it, "⛧", 0xFFDC2626) }
                }
            }
            _uiState.update { it.copy(player = player.copy()) }
            syncDynamicAudio()
        } else {
            triggerBanner(outcome.message, "⚠️", 0xFFEF4444)
        }
    }

    fun useItem(item: Item) {
        val player = _uiState.value.player
        val items = _uiState.value.availableInventory.toMutableList()
        val found = items.find { it.id == item.id } ?: return

        player.currentHp = (player.currentHp + item.hpRestore).coerceAtMost(player.maxHp)
        player.sanity = (player.sanity + item.sanityRestore).coerceAtMost(player.maxSanity)
        player.torchTurns += item.torchAdd
        player.corruption = (player.corruption - item.corruptionCleanse).coerceIn(0, player.maxCorruption)

        if (found.quantity > 1) {
            val idx = items.indexOf(found)
            items[idx] = found.copy(quantity = found.quantity - 1)
        } else {
            items.remove(found)
        }

        if (item.hpRestore > 0) addFloatingFx(player.pos.x, player.pos.y, "+${item.hpRestore} ❤️", 0xFF22C55E)
        if (item.sanityRestore > 0) addFloatingFx(player.pos.x, player.pos.y, "+${item.sanityRestore} 🧠", 0xFF38BDF8)
        if (item.torchAdd > 0) addFloatingFx(player.pos.x, player.pos.y, "+${item.torchAdd} 🔥", 0xFFF59E0B)

        _uiState.update { it.copy(player = player.copy(), availableInventory = items) }
        refreshTacticalGrid()
    }

    fun craftItem(recipe: Recipe) {
        val player = _uiState.value.player
        if (player.scrap < recipe.scrapCost || player.biomass < recipe.biomassCost) {
            triggerBanner("Недостатньо ресурсів для крафту!", "⚠️", 0xFFEF4444)
            return
        }

        player.scrap -= recipe.scrapCost
        player.biomass -= recipe.biomassCost

        val items = _uiState.value.availableInventory.toMutableList()
        val existing = items.find { it.id == recipe.producedItem.id }
        if (existing != null) {
            val idx = items.indexOf(existing)
            items[idx] = existing.copy(quantity = existing.quantity + 1)
        } else {
            items.add(recipe.producedItem.copy(quantity = 1))
        }

        SoundSynthesizer.playHeavySlam()
        triggerBanner("Сковано: ${recipe.resultItemName}", "🛠️", 0xFFF59E0B)
        _uiState.update { it.copy(player = player.copy(), availableInventory = items) }
    }

    fun navigateTo(screen: ScreenState) {
        _uiState.update { it.copy(currentScreen = screen) }
        if (screen == ScreenState.DUNGEON) {
            val queued = pendingReturnMutationSurge
            if (queued != null) {
                pendingReturnMutationSurge = null
                triggerMapMutationSurge(queued)
            }
            refreshTacticalGrid()
        } else {
            syncDynamicAudio()
        }
    }

    fun setMusicVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        AmbientAudioEngine.setMusicVolume(clamped)
        _uiState.update { it.copy(audioState = it.audioState.copy(musicVolume = clamped)) }
    }

    fun setSfxVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        SoundSynthesizer.sfxVolume = clamped
        _uiState.update { it.copy(audioState = it.audioState.copy(sfxVolume = clamped)) }
    }

    fun toggleMute() {
        val nextMuted = !_uiState.value.audioState.isMuted
        SoundSynthesizer.isMuted = nextMuted
        AmbientAudioEngine.setMuted(nextMuted)
        _uiState.update { it.copy(audioState = it.audioState.copy(isMuted = nextMuted)) }
    }

    fun applyPersistedAudioSettings(musicVolume: Float, sfxVolume: Float, isMuted: Boolean) {
        val clampedMusic = musicVolume.coerceIn(0f, 1f)
        val clampedSfx = sfxVolume.coerceIn(0f, 1f)
        SoundSynthesizer.sfxVolume = clampedSfx
        SoundSynthesizer.isMuted = isMuted
        AmbientAudioEngine.setMusicVolume(clampedMusic)
        AmbientAudioEngine.setMuted(isMuted)
        _uiState.update {
            it.copy(
                audioState = it.audioState.copy(
                    musicVolume = clampedMusic,
                    sfxVolume = clampedSfx,
                    isMuted = isMuted
                )
            )
        }
    }

    fun toggleAudioMixer() {
        _uiState.update {
            it.copy(audioState = it.audioState.copy(isMixerExpanded = !it.audioState.isMixerExpanded))
        }
    }

    fun dismissAudioMixer() {
        if (_uiState.value.audioState.isMixerExpanded) {
            _uiState.update {
                it.copy(audioState = it.audioState.copy(isMixerExpanded = false))
            }
        }
    }

    fun computeCombatIntensity(): Float {
        val state = _uiState.value
        val dungeon = currentDungeon ?: return 0f
        if (state.currentScreen == ScreenState.MAIN_MENU || state.currentScreen == ScreenState.GAME_OVER) {
            return 0f
        }

        val player = state.player
        val tiles = dungeon.tiles
        val aliveEnemies = dungeon.enemies.filter { !it.isDead }

        var intensity = 0f
        val visibleEnemies = aliveEnemies.filter { enemy ->
            val inBounds = enemy.pos.x in tiles.indices && enemy.pos.y in tiles[0].indices
            val isVisible = inBounds && tiles[enemy.pos.x][enemy.pos.y].isVisible
            val dist = player.pos.chebyshevDistance(enemy.pos)
            isVisible || dist <= 4
        }

        if (visibleEnemies.isNotEmpty()) {
            val minDist = visibleEnemies.minOf { player.pos.chebyshevDistance(it.pos) }
            val hasBoss = visibleEnemies.any {
                it.archetype == EnemyArchetype.CRUCIBLE_TITAN
            }
            intensity += when {
                hasBoss -> 0.85f
                minDist <= 2 -> 0.70f
                else -> 0.45f
            }
            intensity += ((visibleEnemies.size - 1) * 0.12f).coerceAtMost(0.30f)
        }

        val hpRatio = player.currentHp.toFloat() / player.maxHp.coerceAtLeast(1)
        if (hpRatio <= 0.35f) {
            intensity += 0.20f
        }

        intensity += when (state.timePhase) {
            TimePhase.HOUR_OF_WHISPERS -> 0.10f
            TimePhase.AWAKENING_OF_GOD -> 0.25f
            else -> 0f
        }

        return intensity.coerceIn(0f, 1f)
    }

    private fun resolveAudioProfile(): AmbientTrackProfile {
        val state = _uiState.value
        if (state.currentScreen == ScreenState.MAIN_MENU || state.currentScreen == ScreenState.GAME_OVER) {
            return AmbientTrackProfile.VOID_MENU
        }
        val biome = currentDungeon?.biome ?: DungeonGenerator.biomeForFloor(state.currentFloorNumber)
        return AmbientTrackProfile.fromBiome(biome)
    }

    fun computeWhisperIntensity(): Float {
        val state = _uiState.value
        if (state.currentScreen == ScreenState.MAIN_MENU || state.currentScreen == ScreenState.GAME_OVER) {
            return 0f
        }
        val stability = EvolutionEngine.evaluateStabilityScoreOnly(state.player)
        return EvolutionEngine.whisperIntensityForStability(stability)
    }

    private fun syncDynamicAudio() {
        val profile = resolveAudioProfile()
        val intensity = computeCombatIntensity()
        val whisper = computeWhisperIntensity()
        val audio = _uiState.value.audioState

        AmbientAudioEngine.setProfile(profile)
        AmbientAudioEngine.setCombatIntensity(intensity)
        AmbientAudioEngine.setWhisperIntensity(whisper)
        AmbientAudioEngine.setMusicVolume(audio.musicVolume)
        AmbientAudioEngine.setMuted(audio.isMuted)
        SoundSynthesizer.sfxVolume = audio.sfxVolume
        SoundSynthesizer.isMuted = audio.isMuted

        _uiState.update { current ->
            current.copy(
                audioState = current.audioState.copy(
                    activeProfile = profile,
                    combatIntensity = intensity,
                    whisperIntensity = whisper
                )
            )
        }
    }

    private fun branchColorHex(category: MutationCategory): Long = when (category) {
        MutationCategory.CHTHONIC_FLESH -> 0xFF22C55E
        MutationCategory.IRON_CYBERNETICS -> 0xFFF59E0B
        MutationCategory.OCCULT_SIGIL -> 0xFFA855F7
    }

    private fun branchGlyph(category: MutationCategory): String = when (category) {
        MutationCategory.CHTHONIC_FLESH -> "🧬"
        MutationCategory.IRON_CYBERNETICS -> "⚙️"
        MutationCategory.OCCULT_SIGIL -> "👁️"
    }

    private fun triggerMapMutationSurge(mutation: Mutation) {
        val player = _uiState.value.player
        addMutationSurgeFx(
            MutationSurgeFx(
                playerPos = player.pos,
                mutationName = mutation.name,
                runeGlyph = branchGlyph(mutation.category),
                colorHex = branchColorHex(mutation.category)
            )
        )
    }

    private fun emitOrganIntegrationFx(mutation: Mutation, isUpgrade: Boolean) {
        val pulse = SlotIntegrationPulseFx(
            slot = mutation.slot,
            category = mutation.category,
            isUpgrade = isUpgrade,
            tier = mutation.tier
        )
        _uiState.update { it.copy(activeSlotPulse = pulse) }
        viewModelScope.launch {
            delay(pulse.durationMs + 80)
            _uiState.update { current ->
                if (current.activeSlotPulse?.id == pulse.id) {
                    current.copy(activeSlotPulse = null)
                } else {
                    current
                }
            }
        }

        if (_uiState.value.currentScreen == ScreenState.EVOLUTION_SCREEN) {
            pendingReturnMutationSurge = mutation
        } else {
            triggerMapMutationSurge(mutation)
        }
    }

    private fun addFloatingFx(gridX: Int, gridY: Int, text: String, colorHex: Long, isCrit: Boolean = false) {
        val fx = FloatingFx(
            gridX = gridX,
            gridY = gridY,
            text = text,
            colorHex = colorHex,
            isCrit = isCrit
        )
        _uiState.update { current ->
            // Keep recent FX (pruning older than 1.8 seconds)
            val now = System.currentTimeMillis()
            val fresh = current.floatingFxList.filter { now - it.startTime < 1800 } + fx
            current.copy(floatingFxList = fresh)
        }
    }

    fun addAttackFx(fx: AttackVisualFx) {
        _uiState.update { current ->
            val now = System.currentTimeMillis()
            val fresh = current.activeAttackFx.filter { now - it.startTime < it.durationMs + 100 } + fx
            current.copy(activeAttackFx = fresh)
        }
        viewModelScope.launch {
            delay(fx.durationMs + 50)
            _uiState.update { current ->
                current.copy(activeAttackFx = current.activeAttackFx.filter { it.id != fx.id })
            }
        }
    }

    fun addExplosionFx(fx: ExplosionVisualFx) {
        _uiState.update { current ->
            val now = System.currentTimeMillis()
            val fresh = current.activeExplosions.filter { now - it.startTime < it.durationMs + 100 } + fx
            current.copy(activeExplosions = fresh)
        }
        viewModelScope.launch {
            delay(fx.durationMs + 50)
            _uiState.update { current ->
                current.copy(activeExplosions = current.activeExplosions.filter { it.id != fx.id })
            }
        }
    }

    fun addMutationSurgeFx(fx: MutationSurgeFx) {
        _uiState.update { current ->
            val now = System.currentTimeMillis()
            val fresh = current.activeMutationSurges.filter { now - it.startTime < it.durationMs + 100 } + fx
            current.copy(activeMutationSurges = fresh)
        }
        viewModelScope.launch {
            delay(fx.durationMs + 50)
            _uiState.update { current ->
                current.copy(activeMutationSurges = current.activeMutationSurges.filter { it.id != fx.id })
            }
        }
    }

    fun addEnemyAnimFx(fx: EnemyAnimFx) {
        _uiState.update { current ->
            val now = System.currentTimeMillis()
            val fresh = current.activeEnemyAnims.filter {
                now - it.startTime < it.durationMs + 100 && it.enemyId != fx.enemyId
            } + fx
            current.copy(activeEnemyAnims = fresh)
        }
        viewModelScope.launch {
            delay(fx.durationMs + 50)
            _uiState.update { current ->
                current.copy(activeEnemyAnims = current.activeEnemyAnims.filter { it.id != fx.id })
            }
        }
    }

    private fun triggerBanner(text: String, icon: String, colorHex: Long) {
        val banner = MilestoneBanner(text, icon, colorHex)
        _uiState.update { it.copy(activeBanner = banner) }
        viewModelScope.launch {
            delay(2800)
            _uiState.update { if (it.activeBanner == banner) it.copy(activeBanner = null) else it }
        }
    }
}
