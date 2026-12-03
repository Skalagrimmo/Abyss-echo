package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.CombatEngine
import com.example.engine.DungeonGenerator
import com.example.engine.SoundSynthesizer
import com.example.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import java.io.File

@RunWith(JUnit4::class)
class ExampleRobolectricTest {

    @Test
    fun `read string from resources matches app name`() {
        val stringsXml = File("src/main/res/values/strings.xml")
        val content = if (stringsXml.exists()) stringsXml.readText() else File("app/src/main/res/values/strings.xml").readText()
        assertTrue(content.contains("Ехо Безодні"))
    }

    @Test
    fun `dungeon generator generates valid walkable path and player start`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 12345L)
        assertNotNull(floor)
        assertEquals(1, floor.floorNumber)
        assertTrue(floor.tiles.isNotEmpty())
        assertTrue(floor.tiles[floor.playerStart.x][floor.playerStart.y].isWalkable)
        assertTrue(floor.tiles[floor.exitPos.x][floor.exitPos.y].type == TileType.ELEVATOR_EXIT)
    }

    @Test
    fun `dungeon generator calculates 16-bit autotiling front faces and wall edges`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 42L)
        var foundFrontFace = false
        var foundFloorVariation = false

        for (x in 0 until floor.width) {
            for (y in 0 until floor.height) {
                val tile = floor.tiles[x][y]
                if (tile.wallFrontFace) {
                    foundFrontFace = true
                    assertTrue(y + 1 < floor.height)
                    assertTrue(floor.tiles[x][y + 1].isWalkable)
                }
                if (tile.isWalkable && tile.floorVariation > 0) {
                    foundFloorVariation = true
                }
            }
        }

        assertTrue("Should generate front wall facades for 16-bit 3/4 perspective", foundFrontFace)
        assertTrue("Should generate decorative 16-bit floor variations", foundFloorVariation)
    }

    @Test
    fun `combat engine executes attack and updates combo chain`() {
        val player = Player(
            pos = GridPos(1, 1),
            currentHp = 50,
            maxHp = 50,
            armor = 2,
            sanity = 50
        )
        val enemy = Enemy(
            id = "test_enemy",
            archetype = EnemyArchetype.CRAWLING_SPIDER,
            pos = GridPos(1, 2),
            currentHp = 18,
            maxHp = 18,
            armor = 0
        )
        val floor = DungeonGenerator.generateFloor(1, seed = 12345L)

        val result1 = CombatEngine.executePlayerAttack(
            player = player,
            enemy = enemy,
            targetPos = enemy.pos,
            skill = SkillCatalog.strikeLight,
            tiles = floor.tiles,
            props = floor.props,
            enemies = listOf(enemy)
        )
        assertEquals(ComboStage.LIGHT_1, result1.comboAdvancedTo)
        assertTrue(result1.damageDealt > 0)
        assertTrue(enemy.currentHp < 18)

        val result2 = CombatEngine.executePlayerAttack(
            player = player,
            enemy = enemy,
            targetPos = enemy.pos,
            skill = SkillCatalog.strikeLight,
            tiles = floor.tiles,
            props = floor.props,
            enemies = listOf(enemy)
        )
        assertEquals(ComboStage.LIGHT_2, result2.comboAdvancedTo)
    }

    @Test
    fun `line of sight correctly detects obstacles and blocking props`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 999L)
        val p1 = GridPos(5, 5)
        val p2 = GridPos(5, 8)

        // Clear line between (5,5) and (5,8) if floor tiles are walkable
        floor.tiles[5][5].type = TileType.FLOOR
        floor.tiles[5][6].type = TileType.FLOOR
        floor.tiles[5][7].type = TileType.FLOOR
        floor.tiles[5][8].type = TileType.FLOOR

        val props = mutableListOf<TacticalProp>()
        assertTrue(CombatEngine.hasLineOfSight(p1, p2, floor.tiles, props))

        // Add a blocking crate between them
        val crate = TacticalProp(
            id = "blocking_crate",
            pos = GridPos(5, 6),
            type = TacticalPropType.BARRICADE_CRATE
        )
        props.add(crate)

        assertFalse("Barricade crate should block line of sight", CombatEngine.hasLineOfSight(p1, p2, floor.tiles, props))
    }

    @Test
    fun `explosive barrel detonates and deals damage to surrounding entities`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 555L)
        val barrelPos = GridPos(10, 10)
        val enemyPos = GridPos(10, 11)
        val player = Player(
            pos = GridPos(10, 8), // Distance 2 away from barrel, safe from blast
            currentHp = 50,
            maxHp = 50,
            armor = 1,
            sanity = 50,
            currentAp = 3
        )
        val enemy = Enemy(
            id = "nearby_spider",
            archetype = EnemyArchetype.CRAWLING_SPIDER,
            pos = enemyPos,
            currentHp = 30,
            maxHp = 30
        )
        val barrel = TacticalProp(
            id = "barrel_1",
            pos = barrelPos,
            type = TacticalPropType.EXPLOSIVE_BARREL,
            currentHp = 5 // low HP, 1 strike will detonate
        )
        val props = mutableListOf(barrel)
        val enemies = listOf(enemy)

        // Direct attack on the barrel with strikeLight
        val result = CombatEngine.executePlayerAttack(
            player = player,
            enemy = null,
            targetPos = barrelPos,
            skill = SkillCatalog.strikeLight,
            tiles = floor.tiles,
            props = props,
            enemies = enemies
        )

        assertTrue("Barrel should be destroyed", barrel.isDead)
        assertTrue("Explosion hits should be recorded", result.explosionHits.isNotEmpty())
        assertTrue("Enemy should take splash damage from barrel explosion", enemy.currentHp < 30)
        assertEquals(TileType.EMBER_HEARTH, floor.tiles[barrelPos.x][barrelPos.y].type)
    }

    @Test
    fun `tactical grid computes correct valid target cells based on distance type`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 777L)
        val playerPos = GridPos(10, 10)
        val props = mutableListOf<TacticalProp>()

        // Melee skill (range 1)
        val meleeTargets = CombatEngine.getValidTargetCells(playerPos, SkillCatalog.strikeLight, floor.tiles, props)
        for (cell in meleeTargets) {
            assertEquals(1, playerPos.chebyshevDistance(cell))
        }

        // Reach skill (range 2)
        val reachTargets = CombatEngine.getValidTargetCells(playerPos, SkillCatalog.siphonLash, floor.tiles, props)
        for (cell in reachTargets) {
            assertTrue(playerPos.chebyshevDistance(cell) in 1..2)
        }

        // Ranged skill (range 4)
        val rangedTargets = CombatEngine.getValidTargetCells(playerPos, SkillCatalog.throwTorch, floor.tiles, props)
        for (cell in rangedTargets) {
            assertTrue(playerPos.chebyshevDistance(cell) in 1..4)
        }
    }

    @Test
    fun `harvest catalog generates valid biomechanical mutation choices on victory`() {
        val spiderHarvest = HarvestCatalog.generateHarvestFor(EnemyArchetype.CRAWLING_SPIDER)
        assertEquals("Повзуча Спороноска", spiderHarvest.enemyTitle)
        assertTrue(spiderHarvest.options.isNotEmpty())

        val titanHarvest = HarvestCatalog.generateHarvestFor(EnemyArchetype.CRUCIBLE_TITAN)
        assertEquals("Титан Горнила", titanHarvest.enemyTitle)
        assertTrue(titanHarvest.options.any { it.bonusMaxHp >= 40 })

        // Test mutating character attributes with harvested option
        val player = Player(
            pos = GridPos(0, 0),
            currentHp = 50,
            maxHp = 50,
            armor = 1,
            sanity = 50
        )
        val initialAtk = player.totalAttackPower()

        val automatonHarvest = HarvestCatalog.generateHarvestFor(EnemyArchetype.IRON_AUTOMATON)
        val armOption = automatonHarvest.options.first { it.bonusAttackPower > 0 }

        // Simulate grafting the mutation
        player.armor += armOption.bonusArmor
        val mut = Mutation(
            id = "test_graft",
            name = armOption.title,
            description = armOption.subtitle,
            category = armOption.category,
            slot = armOption.slot,
            tier = 1,
            biomassCost = 0,
            scrapCost = 0,
            sanityCost = 0,
            corruptionIncrease = armOption.corruptionDelta,
            bonusAttackPower = armOption.bonusAttackPower
        )
        player.activeMutations.add(mut)

        assertEquals(initialAtk + armOption.bonusAttackPower, player.totalAttackPower())
        if (armOption.grantedSkill != null) {
            player.knownSkills.add(armOption.grantedSkill)
            assertTrue(player.knownSkills.contains(armOption.grantedSkill))
        }
    }

    @Test
    fun `combat attack produces 16-bit transition AttackVisualFx and barrel explosion FX`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 101L)
        val player = Player(pos = GridPos(5, 5), currentHp = 60, maxHp = 60, armor = 2, sanity = 50)
        val enemy = Enemy(
            id = "test_target",
            archetype = EnemyArchetype.CRAWLING_SPIDER,
            pos = GridPos(5, 6),
            currentHp = 20,
            maxHp = 20
        )
        val barrel = TacticalProp(
            id = "test_barrel",
            pos = GridPos(5, 7),
            type = TacticalPropType.EXPLOSIVE_BARREL,
            currentHp = 1
        )
        val props = mutableListOf(barrel)

        // 1. Melee attack produces MELEE AttackVisualFx
        val meleeResult = CombatEngine.executePlayerAttack(
            player = player,
            enemy = enemy,
            targetPos = enemy.pos,
            skill = SkillCatalog.strikeLight,
            tiles = floor.tiles,
            props = props,
            enemies = listOf(enemy)
        )
        assertNotNull(meleeResult.attackFx)
        assertEquals(AttackDistanceType.MELEE, meleeResult.attackFx?.distanceType)
        assertEquals(player.pos, meleeResult.attackFx?.from)
        assertEquals(enemy.pos, meleeResult.attackFx?.to)

        // 2. Direct attack on barrel produces both RANGED AttackVisualFx and ExplosionVisualFx
        val rangedResult = CombatEngine.executePlayerAttack(
            player = player,
            enemy = null,
            targetPos = barrel.pos,
            skill = SkillCatalog.throwTorch,
            tiles = floor.tiles,
            props = props,
            enemies = listOf(enemy)
        )
        assertNotNull(rangedResult.attackFx)
        assertEquals(AttackDistanceType.RANGED, rangedResult.attackFx?.distanceType)
        assertTrue("Explosion visual FX should be generated for detonated barrel", rangedResult.explosionFxList.isNotEmpty())
        assertEquals(barrel.pos, rangedResult.explosionFxList[0].epicenter)
        assertTrue(rangedResult.explosionFxList[0].debris.isNotEmpty())
    }

    @Test
    fun `endTurn triggers mutation surge animation for equipped biomechanical mutations`() {
        val vm = com.example.viewmodel.GameViewModel()
        vm.startNewGame(Archetype.IRON_DESERTER)

        val player = vm.uiState.value.player
        val testMutation = Mutation(
            id = "test_clockwork",
            name = "Годинникові пружини",
            description = "Збільшує відновлення ОД",
            category = MutationCategory.IRON_CYBERNETICS,
            slot = MutationSlot.CORE,
            tier = 1,
            biomassCost = 0,
            scrapCost = 0,
            sanityCost = 0,
            corruptionIncrease = 5
        )
        player.activeMutations.add(testMutation)

        // Ending turn with active mutations should trigger a MutationSurgeFx
        vm.endTurn()

        val activeSurges = vm.uiState.value.activeMutationSurges
        assertTrue("Active mutation surges should be triggered on turn end", activeSurges.isNotEmpty())
        assertEquals(player.pos, activeSurges.last().playerPos)
        assertEquals(testMutation.name, activeSurges.last().mutationName)
    }

    @Test
    fun `enemy animation phases emit HURT on damage and ATTACK on enemy strike`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 202L)
        val player = Player(pos = GridPos(5, 5), currentHp = 80, maxHp = 80, armor = 2, sanity = 60)
        val enemy = Enemy(
            id = "anim_spider",
            archetype = EnemyArchetype.CRAWLING_SPIDER,
            pos = GridPos(5, 6),
            currentHp = 40,
            maxHp = 40
        )

        // 1. Player attack triggers HURT animation on target enemy
        val attackRes = CombatEngine.executePlayerAttack(
            player = player,
            enemy = enemy,
            targetPos = enemy.pos,
            skill = SkillCatalog.strikeLight,
            tiles = floor.tiles,
            props = mutableListOf(),
            enemies = listOf(enemy)
        )
        assertEquals(1, attackRes.enemyAnimFxList.size)
        assertEquals("anim_spider", attackRes.enemyAnimFxList[0].enemyId)
        assertEquals(EnemyAnimPhase.HURT, attackRes.enemyAnimFxList[0].phase)

        // 2. Enemy turn attack triggers ATTACK lunge animation toward player
        val enemyTurnRes = CombatEngine.processEnemyTurn(
            enemy = enemy,
            player = player,
            tiles = floor.tiles,
            props = emptyList()
        )
        assertNotNull(enemyTurnRes.enemyAnimFx)
        assertEquals("anim_spider", enemyTurnRes.enemyAnimFx?.enemyId)
        assertEquals(EnemyAnimPhase.ATTACK, enemyTurnRes.enemyAnimFx?.phase)
        assertEquals(0, enemyTurnRes.enemyAnimFx?.dirX)
        assertEquals(-1, enemyTurnRes.enemyAnimFx?.dirY)
    }

    @Test
    fun `sprite sheet processor removes white background and slices 3 distinct poses`() {
        val w = 90
        val h = 20
        val white = 0xFFFFFFFF.toInt()
        val dark = 0xFF1A1A1A.toInt()
        val pixels = IntArray(w * h) { white }

        // Draw 3 separated sprite blocks (Idle, Attack, Hurt) with an interior white eye pixel
        fun fillBlock(xRange: IntRange, yRange: IntRange) {
            for (y in yRange) {
                for (x in xRange) {
                    pixels[y * w + x] = dark
                }
            }
        }
        fillBlock(6..20, 4..16)
        pixels[8 * w + 12] = white // Interior white eye must be preserved!
        fillBlock(36..52, 3..16)
        fillBlock(66..82, 5..16)

        val bounds = com.example.ui.screen.EnemySpriteCache.processSheetPixelsAndFindBounds(pixels, w, h)
        assertNotNull("Should slice 3 distinct frames from sprite sheet", bounds)
        val (idle, attack, hurt) = bounds!!
        assertEquals(6, idle.minX)
        assertEquals(20, idle.maxX)
        assertEquals(36, attack.minX)
        assertEquals(52, attack.maxX)
        assertEquals(66, hurt.minX)
        assertEquals(82, hurt.maxX)

        // Exterior corner should be transparent, interior white eye should stay opaque
        assertEquals(0, pixels[0])
        assertEquals(white, pixels[8 * w + 12])
    }

    @Test
    fun `dungeon generator assigns distinct biomechanical tileset per depth tier`() {
        val f1 = DungeonGenerator.generateFloor(1, seed = 313L)
        val f2 = DungeonGenerator.generateFloor(2, seed = 313L)
        val f3 = DungeonGenerator.generateFloor(3, seed = 313L)
        val f4 = DungeonGenerator.generateFloor(4, seed = 313L)

        assertEquals(TilesetBiome.FLESH, f1.biome)
        assertEquals(TilesetBiome.STEEL, f2.biome)
        assertEquals(TilesetBiome.CRUCIBLE, f3.biome)
        assertEquals(TilesetBiome.CRUCIBLE, f4.biome)

        assertEquals(TilesetBiome.FLESH, f1.tiles[f1.playerStart.x][f1.playerStart.y].biome)
        assertEquals(TilesetBiome.STEEL, f2.tiles[f2.playerStart.x][f2.playerStart.y].biome)
        assertEquals(TilesetBiome.CRUCIBLE, f3.tiles[f3.playerStart.x][f3.playerStart.y].biome)
    }

    @Test
    fun `4-bit wallMask and conduitMask match neighboring tile state and guarantee player to exit BFS path`() {
        for (floorNum in 1..3) {
            val floor = DungeonGenerator.generateFloor(floorNum, seed = 9000L + floorNum)
            val w = floor.width
            val h = floor.height

            fun isWall(type: TileType): Boolean =
                type == TileType.VOID || type == TileType.WALL || type == TileType.IRON_WALL

            var hasConduits = false
            for (x in 0 until w) {
                for (y in 0 until h) {
                    val t = floor.tiles[x][y]
                    if (isWall(t.type)) {
                        var expectedMask = 0
                        if (y - 1 < 0 || isWall(floor.tiles[x][y - 1].type)) expectedMask = expectedMask or 1
                        if (x + 1 >= w || isWall(floor.tiles[x + 1][y].type)) expectedMask = expectedMask or 2
                        if (y + 1 >= h || isWall(floor.tiles[x][y + 1].type)) expectedMask = expectedMask or 4
                        if (x - 1 < 0 || isWall(floor.tiles[x - 1][y].type)) expectedMask = expectedMask or 8

                        assertEquals("wallMask mismatch at ($x,$y)", expectedMask, t.wallMask)
                        assertEquals((expectedMask and 4) == 0 && y + 1 < h, t.wallFrontFace)
                        assertEquals(expectedMask == 0, t.isPillar)
                    } else {
                        assertEquals(0, t.wallMask)
                        assertFalse(t.wallFrontFace)
                        if (t.decal == BiomechDecal.FLESH_VEINS ||
                            t.decal == BiomechDecal.COPPER_PIPE ||
                            t.decal == BiomechDecal.RUNIC_SEAM
                        ) {
                            hasConduits = true
                            var expectedConduit = 0
                            if (y - 1 >= 0 && floor.tiles[x][y - 1].decal == t.decal) expectedConduit = expectedConduit or 1
                            if (x + 1 < w && floor.tiles[x + 1][y].decal == t.decal) expectedConduit = expectedConduit or 2
                            if (y + 1 < h && floor.tiles[x][y + 1].decal == t.decal) expectedConduit = expectedConduit or 4
                            if (x - 1 >= 0 && floor.tiles[x - 1][y].decal == t.decal) expectedConduit = expectedConduit or 8
                            assertEquals("conduitMask mismatch at ($x,$y)", expectedConduit, t.conduitMask)
                        }
                    }
                }
            }
            assertTrue("Expected biomechanical floor conduits on floor $floorNum", hasConduits)

            // Verify BFS walkable reachability from playerStart to exitPos
            val visited = Array(w) { BooleanArray(h) }
            val queue = java.util.ArrayDeque<GridPos>()
            queue.add(floor.playerStart)
            visited[floor.playerStart.x][floor.playerStart.y] = true
            var reachedExit = false
            while (queue.isNotEmpty()) {
                val cur = queue.poll() ?: continue
                if (cur == floor.exitPos) {
                    reachedExit = true
                    break
                }
                for (n in cur.adjacentNeighbors(includeDiagonals = false)) {
                    if (n.x in 0 until w && n.y in 0 until h && !visited[n.x][n.y] && floor.tiles[n.x][n.y].isWalkable) {
                        visited[n.x][n.y] = true
                        queue.add(n)
                    }
                }
            }
            assertTrue("Player start must reach elevator exit via walkable BFS path on floor $floorNum", reachedExit)
        }
    }

    @Test
    fun `biomechanical room stamps preserve walkable perimeter and room center`() {
        val w = 15
        val h = 15
        val tiles = Array(w) { x ->
            Array(h) { y ->
                Tile(pos = GridPos(x, y), type = TileType.FLOOR, biome = TilesetBiome.STEEL)
            }
        }
        val roomX = 3
        val roomY = 3
        val roomW = 9
        val roomH = 9
        val stamp = com.example.engine.BiomechRoomStamps.stamps.first { it.id == "steel_piston_bay" }
        com.example.engine.BiomechRoomStamps.applyStampToRoom(
            tiles = tiles,
            roomX = roomX,
            roomY = roomY,
            roomW = roomW,
            roomH = roomH,
            biome = TilesetBiome.STEEL,
            stamp = stamp,
            random = kotlin.random.Random(42L)
        )

        // Room center must remain walkable
        assertTrue(tiles[roomX + roomW / 2][roomY + roomH / 2].isWalkable)
        // Outer perimeter of room must remain walkable
        for (rx in roomX until roomX + roomW) {
            assertTrue(tiles[rx][roomY].isWalkable)
            assertTrue(tiles[rx][roomY + roomH - 1].isWalkable)
        }
        for (ry in roomY until roomY + roomH) {
            assertTrue(tiles[roomX][ry].isWalkable)
            assertTrue(tiles[roomX + roomW - 1][ry].isWalkable)
        }
    }

    @Test
    fun `evolution engine supports bio-bank storage, integration, and salvage`() {
        val player = Player(pos = GridPos(2, 2), currentHp = 80, maxHp = 80, armor = 2, sanity = 60, biomass = 10, scrap = 10)
        val harvest = HarvestCatalog.generateHarvestFor(EnemyArchetype.IRON_AUTOMATON)
        val armOption = harvest.options.first { !it.isResourceSalvage && it.slot == MutationSlot.ARMS }

        val stored = com.example.engine.EvolutionEngine.storeHarvestedOrganInBioBank(player, harvest, armOption)
        assertEquals(1, player.harvestedOrgans.size)
        assertEquals(armOption.title, stored.name)

        // Integrate from Bio-Bank -> equips in ARMS slot at Rank I and removes from Bio-Bank
        val outcome = com.example.engine.EvolutionEngine.integrateBioBankOrgan(player, stored.id)
        assertTrue(outcome.success)
        assertEquals(0, player.harvestedOrgans.size)
        assertEquals(1, player.activeMutations.size)
        assertEquals(1, player.activeMutations[0].tier)
        assertEquals(10 + armOption.bonusAttackPower, player.totalAttackPower())

        // Store second organ and salvage it instead
        val torsoOption = harvest.options.first { !it.isResourceSalvage && it.slot == MutationSlot.TORSO }
        val stored2 = com.example.engine.EvolutionEngine.storeHarvestedOrganInBioBank(player, harvest, torsoOption)
        val prevBio = player.biomass
        val prevScrap = player.scrap
        val (gainedBio, gainedScrap) = com.example.engine.EvolutionEngine.salvageBioBankOrgan(player, stored2.id)
        assertTrue(gainedBio > 0 && gainedScrap > 0)
        assertEquals(prevBio + gainedBio, player.biomass)
        assertEquals(prevScrap + gainedScrap, player.scrap)
        assertTrue(player.harvestedOrgans.isEmpty())
    }

    @Test
    fun `evolution engine upgrades matching slot up to rank 3 and cleanly replaces conflicting organs`() {
        val player = Player(pos = GridPos(2, 2), currentHp = 80, maxHp = 80, armor = 2, sanity = 70)
        val chitin = MutationCatalog.allMutations.first { it.id == "mut_chitin_carapace" } // TORSO +20 HP, +3 Armor

        // Rank I
        val res1 = com.example.engine.EvolutionEngine.integrateMutation(player, chitin, deductCosts = false)
        assertEquals(com.example.engine.EvolutionActionType.INSTALLED_NEW, res1.actionType)
        assertEquals(1, res1.resultingMutation?.tier)
        assertEquals(100, player.maxHp)
        assertEquals(5, player.totalArmor())

        // Rank II upgrade
        val res2 = com.example.engine.EvolutionEngine.integrateMutation(player, chitin, deductCosts = false)
        assertEquals(com.example.engine.EvolutionActionType.UPGRADED_RANK, res2.actionType)
        assertEquals(2, res2.resultingMutation?.tier)
        assertEquals(110, player.maxHp) // base 80 + (20 * 1.5 = 30)
        assertEquals(6, player.totalArmor()) // base 2 + (3 * 1.5 = 4)

        // Rank III upgrade
        val res3 = com.example.engine.EvolutionEngine.integrateMutation(player, chitin, deductCosts = false)
        assertEquals(com.example.engine.EvolutionActionType.UPGRADED_RANK, res3.actionType)
        assertEquals(3, res3.resultingMutation?.tier)
        assertEquals(120, player.maxHp) // base 80 + (20 * 2 = 40)
        assertEquals(8, player.totalArmor()) // base 2 + (3 * 2 = 6)

        // Fourth attempt should report MAX_RANK_REACHED
        val res4 = com.example.engine.EvolutionEngine.integrateMutation(player, chitin, deductCosts = false)
        assertFalse(res4.success)
        assertEquals(com.example.engine.EvolutionActionType.MAX_RANK_REACHED, res4.actionType)

        // Replace TORSO with Iron Exoskeleton (+5 Armor, +0 HP) -> cleanly removes Chitin HP without stat leak
        val exo = MutationCatalog.allMutations.first { it.id == "mut_plated_exoskeleton" }
        val replaceRes = com.example.engine.EvolutionEngine.integrateMutation(player, exo, deductCosts = false)
        assertEquals(com.example.engine.EvolutionActionType.REPLACED_EXISTING, replaceRes.actionType)
        assertEquals(1, player.activeMutations.count { it.slot == MutationSlot.TORSO })
        assertEquals(80, player.maxHp) // back to base 80!
        assertEquals(7, player.totalArmor()) // base 2 + 5 exoskeleton, no double counting!
    }

    @Test
    fun `branch synergies and passive combat traits activate properly in combat`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 4242L)
        val player = Player(pos = GridPos(5, 5), currentHp = 80, maxHp = 80, armor = 2, sanity = 60, biomass = 200, scrap = 200)

        // Equip 3 Chthonic Flesh organs -> triggers both Minor (2+) and Apex (3+) Flesh Synergies
        val fleshArms = MutationCatalog.allMutations.first { it.id == "mut_siphon_tendrils" }
        val fleshTorso = MutationCatalog.allMutations.first { it.id == "mut_chitin_carapace" }
        val fleshLegs = MutationCatalog.allMutations.first { it.id == "mut_acid_glands" }
        com.example.engine.EvolutionEngine.integrateMutation(player, fleshArms, deductCosts = true)
        com.example.engine.EvolutionEngine.integrateMutation(player, fleshTorso, deductCosts = true)
        val apexOutcome = com.example.engine.EvolutionEngine.integrateMutation(player, fleshLegs, deductCosts = true)

        assertTrue(apexOutcome.success)
        assertNotNull(apexOutcome.unlockedSynergyTitle)
        assertTrue(com.example.engine.EvolutionEngine.isMinorSynergyActive(player, MutationCategory.CHTHONIC_FLESH))
        assertTrue(com.example.engine.EvolutionEngine.isApexSynergyActive(player, MutationCategory.CHTHONIC_FLESH))
        assertTrue(player.biomass < 200) // Lab costs were actually deducted!

        // Test Chitin Thorns passive in enemy turn
        val spider = Enemy(
            id = "thorns_target",
            archetype = EnemyArchetype.CRAWLING_SPIDER,
            pos = GridPos(5, 6),
            currentHp = 3,
            maxHp = 18,
            armor = 0
        )
        val turnRes = CombatEngine.processEnemyTurn(spider, player, floor.tiles, emptyList())
        assertTrue("Chitin carapace thorns should kill 3 HP attacker", turnRes.enemyDiedFromThorns)
        assertTrue(spider.isDead)
    }

    @Test
    fun `organ integration emits branch-colored slot pulse and synchronized map surge`() {
        val vm = com.example.viewmodel.GameViewModel()
        vm.startNewGame(Archetype.IRON_DESERTER)

        // Navigate into Evolution Laboratory and graft a Steel Cybernetic arm mutation
        vm.navigateTo(com.example.viewmodel.ScreenState.EVOLUTION_SCREEN)
        val piston = MutationCatalog.allMutations.first { it.id == "mut_hydraulic_piston" } // IRON_CYBERNETICS
        vm.acquireMutation(piston, deductCosts = false)

        val pulse = vm.uiState.value.activeSlotPulse
        assertNotNull("Slot integration should emit activeSlotPulse", pulse)
        assertEquals(MutationSlot.ARMS, pulse?.slot)
        assertEquals(MutationCategory.IRON_CYBERNETICS, pulse?.category)
        assertFalse(pulse?.isUpgrade ?: true)

        // Upgrade same slot to Rank II -> should mark pulse.isUpgrade = true
        vm.acquireMutation(piston, deductCosts = false)
        val upgradePulse = vm.uiState.value.activeSlotPulse
        assertNotNull(upgradePulse)
        assertTrue("Second integration of same lineage should emit upgrade pulse", upgradePulse?.isUpgrade == true)
        assertEquals(2, upgradePulse?.tier)

        // Returning from Evolution Lab to Dungeon should emit synchronized MutationSurgeFx in Steel amber color
        vm.navigateTo(com.example.viewmodel.ScreenState.DUNGEON)
        val surges = vm.uiState.value.activeMutationSurges
        assertTrue("Returning to dungeon after lab integration should trigger synchronized map surge", surges.isNotEmpty())
        assertEquals(0xFFF59E0B, surges.last().colorHex)
    }

    @Test
    fun `ambient drone synthesizer generates distinct tier drones with smooth crossfade and combat surge`() {
        val synth = com.example.engine.AmbientDroneSynthesizer(sampleRate = 22050)
        synth.setMusicVolume(0.8f)

        val fleshBuf = ShortArray(2048)
        synth.setProfile(AmbientTrackProfile.FLESH_CATACOMBS)
        // Render past crossfade (2s = 44100 samples)
        repeat(24) { synth.renderBuffer(fleshBuf) }
        assertEquals(1f, synth.currentCrossfadeProgress, 0.001f)
        assertTrue("Flesh drone must emit non-silent PCM waveform", fleshBuf.any { kotlin.math.abs(it.toInt()) > 200 })

        // Crossfade to Steel Foundry starts smoothly from 0f and finishes at 1f
        synth.setProfile(AmbientTrackProfile.STEEL_FOUNDRY)
        val transitionBuf = ShortArray(1024)
        synth.renderBuffer(transitionBuf)
        assertTrue("Crossfade should progress gradually over time", synth.currentCrossfadeProgress in 0.01f..0.99f)

        repeat(45) { synth.renderBuffer(transitionBuf) }
        assertEquals(1f, synth.currentCrossfadeProgress, 0.001f)

        // Switch to Crucible Abyss and increase combat intensity
        synth.setProfile(AmbientTrackProfile.CRUCIBLE_ABYSS)
        synth.setCombatIntensity(1.0f)
        repeat(45) { synth.renderBuffer(transitionBuf) }
        assertTrue("Smoothed combat intensity should rise near 1.0", synth.currentSmoothedIntensity > 0.85f)
        assertTrue("Crucible combat drone must emit strong signal", transitionBuf.any { kotlin.math.abs(it.toInt()) > 500 })

        // Muting smoothly drives output to zero
        synth.setMuted(true)
        val muteBuf = ShortArray(2048)
        repeat(8) { synth.renderBuffer(muteBuf) }
        val peakMuted = muteBuf.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Muted drone output should decay to silence (peak=$peakMuted)", peakMuted < 20)
    }

    @Test
    fun `game viewmodel updates ambient track profile per tier, combat surge, and independent volumes`() {
        val vm = com.example.viewmodel.GameViewModel()
        assertEquals(AmbientTrackProfile.VOID_MENU, vm.uiState.value.audioState.activeProfile)

        // Start game -> Floor 1 (FLESH)
        vm.startNewGame(Archetype.IRON_DESERTER)
        assertEquals(AmbientTrackProfile.FLESH_CATACOMBS, vm.uiState.value.audioState.activeProfile)
        assertEquals(AmbientTrackProfile.fromBiome(TilesetBiome.STEEL), AmbientTrackProfile.STEEL_FOUNDRY)
        assertEquals(AmbientTrackProfile.fromBiome(TilesetBiome.CRUCIBLE), AmbientTrackProfile.CRUCIBLE_ABYSS)

        // Independent Music & SFX volume controls
        vm.setMusicVolume(0.35f)
        vm.setSfxVolume(0.95f)
        assertEquals(0.35f, vm.uiState.value.audioState.musicVolume, 0.001f)
        assertEquals(0.95f, vm.uiState.value.audioState.sfxVolume, 0.001f)
        assertEquals(0.95f, com.example.engine.SoundSynthesizer.sfxVolume, 0.001f)

        // Toggle HUD mixer overlay & mute state
        vm.toggleAudioMixer()
        assertTrue(vm.uiState.value.audioState.isMixerExpanded)
        vm.toggleMute()
        assertTrue(vm.uiState.value.audioState.isMuted)
        vm.toggleMute()
        assertFalse(vm.uiState.value.audioState.isMuted)
        vm.dismissAudioMixer()
        assertFalse(vm.uiState.value.audioState.isMixerExpanded)

        // Nearby visible enemy elevates combat intensity above surge threshold
        val dungeon = vm.currentDungeon!!
        val player = vm.uiState.value.player
        dungeon.enemies.clear()
        dungeon.enemies.add(
            Enemy(
                id = "close_threat",
                archetype = EnemyArchetype.CRUCIBLE_TITAN,
                pos = GridPos(player.pos.x, player.pos.y + 1),
                currentHp = 50,
                maxHp = 50
            )
        )
        vm.endTurn()
        assertTrue(
            "Visible boss threat should activate combat surge intensity",
            vm.uiState.value.audioState.combatIntensity >= 0.7f
        )
        assertTrue(vm.uiState.value.audioState.isCombatSurgeActive)

        // Returning to Main Menu switches profile back to VOID_MENU with 0 combat intensity
        vm.navigateTo(com.example.viewmodel.ScreenState.MAIN_MENU)
        assertEquals(AmbientTrackProfile.VOID_MENU, vm.uiState.value.audioState.activeProfile)
        assertEquals(0f, vm.uiState.value.audioState.combatIntensity, 0.001f)
    }

    @Test
    fun `tactical grid BFS scales movement and attack cells by unit characteristics, hazards, and stunned state`() {
        val floor = DungeonGenerator.generateFloor(1, seed = 2026L)
        // Carve open 9x9 discovered walkable room around (10, 10)
        for (x in 6..14) {
            for (y in 6..14) {
                floor.tiles[x][y].type = TileType.FLOOR
                floor.tiles[x][y].isDiscovered = true
                floor.tiles[x][y].isVisible = true
            }
        }
        floor.tiles[11][10].type = TileType.TOXIC_MIRE // difficult terrain (+1 AP unless mitigated)
        floor.props.clear()

        val basePlayer = Player(
            pos = GridPos(10, 10),
            currentHp = 80,
            maxHp = 80,
            armor = 2,
            sanity = 60,
            currentAp = 2,
            maxAp = 3,
            freeStepsRemaining = 0,
            archetype = Archetype.IRON_DESERTER
        )
        val baseGrid = CombatEngine.computeMovementGrid(basePlayer, floor.tiles, floor.props, emptyList())
        assertEquals(1, baseGrid.moveCosts[GridPos(9, 10)])
        assertEquals(2, baseGrid.moveCosts[GridPos(8, 10)])
        assertFalse("With 2 AP, 3 steps away should be unreachable", baseGrid.moveCosts.containsKey(GridPos(7, 10)))
        assertEquals(2, baseGrid.moveCosts[GridPos(11, 10)]) // 1 base + 1 mire extra AP

        // Chrono Outcast + Clockwork Legs -> free stride steps + extended reach
        val agilePlayer = basePlayer.copy(
            archetype = Archetype.CHRONO_OUTCAST,
            freeStepsRemaining = 2
        )
        val agileGrid = CombatEngine.computeMovementGrid(agilePlayer, floor.tiles, floor.props, emptyList())
        assertEquals(0, agileGrid.moveCosts[GridPos(9, 10)])
        assertEquals(0, agileGrid.moveCosts[GridPos(8, 10)])
        assertEquals(1, agileGrid.moveCosts[GridPos(7, 10)])
        assertTrue("2 AP + 2 free stride reaches 4 steps away", agileGrid.moveCosts.containsKey(GridPos(6, 10)))

        // Ranged skill extends +1 range with VOID_CRIT_DARKNESS / high FOV
        val eyeMutation = MutationCatalog.allMutations.first { it.id == "mut_abyssal_eye" }
        val ocularPlayer = basePlayer.copy(fovRadius = 9, activeMutations = mutableListOf(eyeMutation))
        assertEquals(3, CombatEngine.effectiveSkillRange(basePlayer, SkillCatalog.throwTorch))
        assertEquals(4, CombatEngine.effectiveSkillRange(ocularPlayer, SkillCatalog.throwTorch))
        val extendedTargets = CombatEngine.getValidTargetCells(ocularPlayer.pos, SkillCatalog.throwTorch, floor.tiles, floor.props, ocularPlayer)
        assertTrue(extendedTargets.contains(GridPos(14, 10)))

        // Stunned unit has empty movement & attack grid
        val stunnedPlayer = agilePlayer.copy(statuses = mutableListOf(StatusEffect(StatusEffectType.STUNNED, 1)))
        val stunnedGrid = CombatEngine.computeTacticalGrid(stunnedPlayer, SkillCatalog.strikeLight, floor.tiles, floor.props, emptyList(), null)
        assertTrue(stunnedGrid.moveCosts.isEmpty())
        assertTrue(stunnedGrid.attackCells.isEmpty())
        assertFalse(stunnedGrid.canAffordSkill)

        // Enemy threat overlay & explosive barrel AoE preview
        val spider = Enemy(id = "e1", archetype = EnemyArchetype.CRAWLING_SPIDER, pos = GridPos(12, 10), currentHp = 18)
        val barrel = TacticalProp(id = "b1", pos = GridPos(11, 9), type = TacticalPropType.EXPLOSIVE_BARREL, currentHp = 10)
        val threats = CombatEngine.computeEnemyThreatCells(listOf(spider), floor.tiles, listOf(barrel))
        assertTrue(threats.contains(GridPos(11, 10)))
        val aoe = CombatEngine.computeAoePreviewCells(barrel.pos, SkillCatalog.throwTorch, floor.tiles, listOf(barrel))
        assertTrue("Barrel target should preview 3x3 blast radius", aoe.contains(GridPos(12, 10)))
    }

    @Test
    fun `two-tap tactical grid interaction previews path and AP cost before moving hero`() {
        val vm = com.example.viewmodel.GameViewModel()
        vm.startNewGame(Archetype.IRON_DESERTER)
        vm.currentDungeon?.pendingDilemma = null

        val startPos = vm.uiState.value.player.pos
        val grid = vm.uiState.value.tacticalGrid
        assertTrue("Initial tactical grid should have reachable cells", grid.moveCosts.isNotEmpty())

        // Pick a safe reachable tile >= 2 steps away (or farthest reachable)
        val destEntry = grid.movePaths.entries
            .filter { entry -> entry.value.none { grid.hazardMoveCells.contains(it) } }
            .maxByOrNull { it.value.size }
            ?: grid.movePaths.entries.maxByOrNull { it.value.size }!!
        val destPos = destEntry.key
        val expectedCost = grid.moveCosts[destPos]!!
        val startAp = vm.uiState.value.player.currentAp

        // 1st tap: previews path and AP cost without moving player yet
        vm.handleTileClick(destPos)
        assertEquals(startPos, vm.uiState.value.player.pos)
        assertEquals(destPos, vm.uiState.value.routePreview.targetPos)
        assertEquals(expectedCost, vm.uiState.value.routePreview.apCost)
        assertEquals(destEntry.value, vm.uiState.value.routePreview.path)

        // 2nd tap: executes step-by-step movement to destination and clears preview
        vm.handleTileClick(destPos)
        assertEquals(destPos, vm.uiState.value.player.pos)
        assertNull(vm.uiState.value.routePreview.targetPos)
        assertEquals((startAp - expectedCost).coerceAtLeast(0), vm.uiState.value.player.currentAp)
    }

    @Test
    fun `damage forecast accounts for armor combo guaranteed crit and lethality`() {
        val player = Player(
            pos = GridPos(10, 10),
            currentHp = 80,
            maxHp = 80,
            armor = 2,
            sanity = 70,
            currentAp = 3,
            maxAp = 3,
            comboStage = ComboStage.READY,
            comboHits = 0
        )
        val armoredEnemy = Enemy(
            id = "armored_warden",
            archetype = EnemyArchetype.CRUCIBLE_TITAN,
            pos = GridPos(11, 10),
            currentHp = 22,
            maxHp = 60,
            armor = 4
        )

        val baseForecast = CombatEngine.computeAttackDamageForecast(
            player = player,
            enemy = armoredEnemy,
            skill = SkillCatalog.strikeLight,
            isInRange = true,
            canAffordAp = true
        )
        assertEquals(armoredEnemy.armor, baseForecast.armorBlocked)
        assertTrue(baseForecast.maxDamage > baseForecast.minDamage)
        assertTrue(baseForecast.critChancePercent in 1..85)
        assertFalse(baseForecast.isGuaranteedLethal)

        // Primed combo heavy strike guarantees crit and 2.0x combo multiplier -> min == max and lethal
        val primedPlayer = player.copy(comboStage = ComboStage.HEAVY_PRIMED, comboHits = 3)
        val finisherForecast = CombatEngine.computeAttackDamageForecast(
            player = primedPlayer,
            enemy = armoredEnemy,
            skill = SkillCatalog.strikeHeavy,
            isInRange = true,
            canAffordAp = true
        )
        assertEquals(100, finisherForecast.critChancePercent)
        assertEquals(finisherForecast.minDamage, finisherForecast.maxDamage)
        assertTrue(finisherForecast.isGuaranteedLethal)
        assertTrue(finisherForecast.isPotentialLethal)
    }

    @Test
    fun `view model updates targetForecast when switching skills and target enemy`() {
        val vm = com.example.viewmodel.GameViewModel()
        vm.startNewGame(Archetype.IRON_DESERTER)

        val playerPos = vm.uiState.value.player.pos
        val currentFloor = vm.currentDungeon!!
        val adjacentPos = GridPos(playerPos.x + 1, playerPos.y)
        currentFloor.tiles[adjacentPos.x][adjacentPos.y].type = TileType.FLOOR
        currentFloor.tiles[adjacentPos.x][adjacentPos.y].isDiscovered = true
        currentFloor.tiles[adjacentPos.x][adjacentPos.y].isVisible = true
        val testEnemy = Enemy(
            id = "test_dummy",
            archetype = EnemyArchetype.CRAWLING_SPIDER,
            pos = adjacentPos,
            currentHp = 18,
            maxHp = 18,
            armor = 1
        )
        currentFloor.enemies.clear()
        currentFloor.enemies.add(testEnemy)
        vm.selectEnemyTarget(testEnemy.id)

        val lightForecast = vm.uiState.value.targetForecast
        assertNotNull(lightForecast)
        assertEquals(testEnemy.id, lightForecast!!.enemyId)
        assertEquals(SkillCatalog.strikeLight.id, lightForecast.skillId)
        assertTrue(lightForecast.isInRange)
        assertTrue(lightForecast.canAffordAp)

        vm.selectSkill(SkillCatalog.strikeHeavy)
        val heavyForecast = vm.uiState.value.targetForecast
        assertNotNull(heavyForecast)
        assertEquals(SkillCatalog.strikeHeavy.id, heavyForecast!!.skillId)
        assertTrue(heavyForecast.maxDamage > lightForecast.maxDamage)
    }

    @Test
    fun `sound synthesizer mechanical UI click respects low frequency profile, cooldown, and mute`() {
        val prevMuted = SoundSynthesizer.isMuted
        val prevVol = SoundSynthesizer.sfxVolume
        try {
            SoundSynthesizer.isMuted = false
            SoundSynthesizer.sfxVolume = 0.85f
            SoundSynthesizer.resetUiClickStatsForTest()

            val buffer = SoundSynthesizer.generateUiClickBuffer()
            assertTrue("UI click should be crisp ~24ms (~500+ samples at 22050Hz)", buffer.size in 450..650)
            var zeroCrossings = 0
            for (i in 1 until buffer.size) {
                if ((buffer[i - 1] < 0 && buffer[i] >= 0) || (buffer[i - 1] >= 0 && buffer[i] < 0)) {
                    zeroCrossings++
                }
            }
            // 70-130 Hz over 24 ms has roughly 2..6 cycles -> ~4..12 zero crossings
            assertTrue("Expected low-frequency mechanical sub-click cycles, got $zeroCrossings crossings", zeroCrossings in 3..14)
            // Tail must decay cleanly
            assertTrue(kotlin.math.abs(buffer.last().toInt()) < 300)

            assertTrue(SoundSynthesizer.playUiClick(nowMs = 1000L))
            assertFalse("Anti-spam cooldown should suppress rapid repeat at +20ms", SoundSynthesizer.playUiClick(nowMs = 1020L))
            assertEquals(1, SoundSynthesizer.uiClickTriggerCount)

            assertTrue("Cooldown should allow next click at +60ms", SoundSynthesizer.playUiClick(nowMs = 1060L))
            assertEquals(2, SoundSynthesizer.uiClickTriggerCount)

            SoundSynthesizer.isMuted = true
            assertFalse("Muted synthesizer must suppress UI click", SoundSynthesizer.playUiClick(nowMs = 2000L))
            SoundSynthesizer.isMuted = false
            SoundSynthesizer.sfxVolume = 0.0f
            assertFalse("Zero SFX volume must suppress UI click", SoundSynthesizer.playUiClick(nowMs = 3000L))
            assertEquals(2, SoundSynthesizer.uiClickTriggerCount)
        } finally {
            SoundSynthesizer.isMuted = prevMuted
            SoundSynthesizer.sfxVolume = prevVol
            SoundSynthesizer.resetUiClickStatsForTest()
        }
    }

    @Test
    fun `view model emits UI click on skill switch, target change, and route preview`() {
        val prevMuted = SoundSynthesizer.isMuted
        val prevVol = SoundSynthesizer.sfxVolume
        try {
            SoundSynthesizer.isMuted = false
            SoundSynthesizer.sfxVolume = 0.85f
            val vm = com.example.viewmodel.GameViewModel()
            vm.startNewGame(Archetype.IRON_DESERTER)
            SoundSynthesizer.resetUiClickStatsForTest()

            // 1. Switching skill triggers UI click
            vm.selectSkill(SkillCatalog.strikeHeavy)
            assertEquals(1, SoundSynthesizer.uiClickTriggerCount)

            // Selecting same skill does not replay click
            Thread.sleep(65)
            vm.selectSkill(SkillCatalog.strikeHeavy)
            assertEquals(1, SoundSynthesizer.uiClickTriggerCount)

            // 2. Selecting a new enemy target plays UI click
            val currentFloor = vm.currentDungeon!!
            val enemyA = Enemy("e_a", EnemyArchetype.CRAWLING_SPIDER, GridPos(0, 0), currentHp = 18)
            val enemyB = Enemy("e_b", EnemyArchetype.SLAG_HOUND, GridPos(1, 0), currentHp = 20)
            currentFloor.enemies.clear()
            currentFloor.enemies.addAll(listOf(enemyA, enemyB))

            Thread.sleep(65)
            vm.selectEnemyTarget("e_b")
            assertEquals(2, SoundSynthesizer.uiClickTriggerCount)

            // 3. First tap on reachable grid cell previews route and emits UI click
            val moveDest = vm.uiState.value.tacticalGrid.moveCosts.keys.firstOrNull()
            assertNotNull(moveDest)
            Thread.sleep(65)
            vm.handleTileClick(moveDest!!)
            assertEquals(moveDest, vm.uiState.value.routePreview.targetPos)
            assertEquals(3, SoundSynthesizer.uiClickTriggerCount)
        } finally {
            SoundSynthesizer.isMuted = prevMuted
            SoundSynthesizer.sfxVolume = prevVol
            SoundSynthesizer.resetUiClickStatsForTest()
        }
    }

    @Test
    fun `evolution engine evaluates organism and slot stability with synergy and delta preview`() {
        val cleanPlayer = Player(
            pos = GridPos(5, 5),
            currentHp = 90,
            maxHp = 90,
            armor = 2,
            sanity = 75,
            corruption = 0,
            biomass = 60,
            scrap = 60
        )
        val cleanReport = com.example.engine.EvolutionEngine.evaluateStability(cleanPlayer)
        assertEquals(100, cleanReport.overallPercent)
        assertEquals(StabilityTier.OPTIMAL, cleanReport.tier)
        assertFalse(cleanReport.stabilizationPlan.canStabilize)

        // Preview adding a heavy occult mutation without mutating the player
        val bloodSigil = MutationCatalog.allMutations.first { it.id == "mut_blood_inscription" }
        val delta = com.example.engine.EvolutionEngine.previewStabilityDelta(cleanPlayer, bloodSigil, deductCosts = true)
        assertEquals(100, delta.beforePercent)
        assertTrue("Expected integration to reduce stability, delta=${delta.deltaPercent}", delta.deltaPercent < 0)
        assertEquals(0, cleanPlayer.activeMutations.size) // non-mutating preview

        // Conflicting branches + high corruption + low sanity drive organism and slots into UNSTABLE / COLLAPSE
        val overloadedPlayer = cleanPlayer.copy(
            sanity = 18,
            corruption = 68,
            activeMutations = mutableListOf(
                MutationCatalog.allMutations.first { it.id == "mut_abyssal_eye" }.copy(tier = 3, isAcquired = true),
                MutationCatalog.allMutations.first { it.id == "mut_hydraulic_piston" }.copy(tier = 2, isAcquired = true),
                bloodSigil.copy(tier = 2, isAcquired = true)
            )
        )
        val overloadedReport = com.example.engine.EvolutionEngine.evaluateStability(overloadedPlayer)
        assertTrue(
            "Expected UNSTABLE or COLLAPSE, got ${overloadedReport.tier} (${overloadedReport.overallPercent}%)",
            overloadedReport.tier == StabilityTier.UNSTABLE || overloadedReport.tier == StabilityTier.COLLAPSE
        )
        assertTrue(overloadedReport.stabilizationPlan.canStabilize)
        assertEquals(3, overloadedReport.activeBranchCount)

        val headSlotReport = overloadedReport.slotReports[MutationSlot.HEAD]!!
        assertTrue(headSlotReport.stabilityPercent < 45)
    }

    @Test
    fun `stabilizeMutations restores stability and low stability applies passive turn risk`() {
        val vm = com.example.viewmodel.GameViewModel()
        vm.startNewGame(Archetype.IRON_DESERTER)

        val player = vm.uiState.value.player
        player.biomass = 50
        player.scrap = 50
        player.corruption = 65
        player.sanity = 20
        player.activeMutations.clear()
        player.activeMutations.add(
            MutationCatalog.allMutations.first { it.id == "mut_blood_inscription" }.copy(tier = 2, isAcquired = true)
        )
        player.activeMutations.add(
            MutationCatalog.allMutations.first { it.id == "mut_abyssal_eye" }.copy(tier = 2, isAcquired = true)
        )

        val beforeReport = com.example.engine.EvolutionEngine.evaluateStability(player)
        assertTrue(beforeReport.tier == StabilityTier.UNSTABLE || beforeReport.tier == StabilityTier.COLLAPSE)

        // Passive turn-end risk reduces sanity (and HP if COLLAPSE)
        val sanityBeforeRisk = player.sanity
        val riskEffect = com.example.engine.EvolutionEngine.applyInstabilityTurnEffects(player)
        assertTrue(riskEffect.sanityLost > 0)
        assertTrue(player.sanity < sanityBeforeRisk)

        // Stabilizing via ViewModel spends resources, lowers corruption, raises sanity and stability
        val bioBefore = player.biomass
        val scrapBefore = player.scrap
        val corruptionBefore = player.corruption
        val stabilityBeforeAction = com.example.engine.EvolutionEngine.evaluateStability(player).overallPercent

        vm.stabilizeMutations()
        val afterPlayer = vm.uiState.value.player
        val afterReport = com.example.engine.EvolutionEngine.evaluateStability(afterPlayer)

        assertTrue(afterPlayer.biomass < bioBefore)
        assertTrue(afterPlayer.scrap < scrapBefore)
        assertTrue(afterPlayer.corruption < corruptionBefore)
        assertTrue(afterReport.overallPercent > stabilityBeforeAction)
    }

    @Test
    fun `overheat threshold activates below 20 percent, triggers alarm pulse, and clears upon stabilization`() {
        val prevMuted = SoundSynthesizer.isMuted
        val prevVol = SoundSynthesizer.sfxVolume
        try {
            SoundSynthesizer.isMuted = false
            SoundSynthesizer.sfxVolume = 0.85f
            SoundSynthesizer.resetUiClickStatsForTest()

            // Verify overheat pulse buffer waveform (dual low-freq pulse ~150ms)
            val pulseBuf = SoundSynthesizer.generateOverheatPulseBuffer()
            assertTrue(pulseBuf.size in 3000..3600)
            assertTrue(SoundSynthesizer.playOverheatPulse(nowMs = 1000L))
            assertFalse("Cooldown suppresses rapid overheat repeat", SoundSynthesizer.playOverheatPulse(nowMs = 1100L))
            assertEquals(1, SoundSynthesizer.overheatPulseCount)

            val vm = com.example.viewmodel.GameViewModel()
            vm.startNewGame(Archetype.IRON_DESERTER)
            SoundSynthesizer.resetUiClickStatsForTest()

            val player = vm.uiState.value.player
            player.biomass = 120
            player.scrap = 120
            player.sanity = 32
            player.corruption = 45
            player.activeMutations.clear()
            player.activeMutations.add(
                MutationCatalog.allMutations.first { it.id == "mut_abyssal_eye" }.copy(tier = 3, isAcquired = true)
            )
            player.activeMutations.add(
                MutationCatalog.allMutations.first { it.id == "mut_hydraulic_piston" }.copy(tier = 2, isAcquired = true)
            )

            // Above 20% before adding final conflicting occult mutation
            val beforeReport = com.example.engine.EvolutionEngine.evaluateStability(player)
            assertFalse("Expected non-overheated state >= 20%, got ${beforeReport.overallPercent}%", beforeReport.isOverheated)

            // Acquiring occult core drops stability < 20% -> triggers overheat state & warning pulse
            val bloodSigil = MutationCatalog.allMutations.first { it.id == "mut_blood_inscription" }
            vm.acquireMutation(bloodSigil, deductCosts = false)
            val overheatedReport = com.example.engine.EvolutionEngine.evaluateStability(vm.uiState.value.player)
            assertTrue("Expected < 20% stability, got ${overheatedReport.overallPercent}%", overheatedReport.overallPercent < 20)
            assertTrue(overheatedReport.isOverheated)
            assertTrue(com.example.engine.EvolutionEngine.isOverheated(vm.uiState.value.player))
            assertEquals(1, SoundSynthesizer.overheatPulseCount)

            // Stabilizing cools organism back to >= 20%
            vm.stabilizeMutations()
            val cooledReport = com.example.engine.EvolutionEngine.evaluateStability(vm.uiState.value.player)
            assertTrue("Expected stabilization recovery >= 20%, got ${cooledReport.overallPercent}%", cooledReport.overallPercent >= 20)
            assertFalse(cooledReport.isOverheated)
        } finally {
            SoundSynthesizer.isMuted = prevMuted
            SoundSynthesizer.sfxVolume = prevVol
            SoundSynthesizer.resetUiClickStatsForTest()
        }
    }

    @Test
    fun `evolution engine maps stability to procedural whisper intensity monotonically`() {
        assertEquals(0f, com.example.engine.EvolutionEngine.whisperIntensityForStability(100), 0.0001f)
        assertEquals(0f, com.example.engine.EvolutionEngine.whisperIntensityForStability(75), 0.0001f)

        val at60 = com.example.engine.EvolutionEngine.whisperIntensityForStability(60)
        val at35 = com.example.engine.EvolutionEngine.whisperIntensityForStability(35)
        val at20 = com.example.engine.EvolutionEngine.whisperIntensityForStability(20)
        val at10 = com.example.engine.EvolutionEngine.whisperIntensityForStability(10)
        val at0 = com.example.engine.EvolutionEngine.whisperIntensityForStability(0)

        assertTrue("Expected subtle whisper at 60%, got $at60", at60 in 0.05f..0.40f)
        assertTrue("Expected louder whisper at 35% ($at35) > 60% ($at60)", at35 > at60)
        assertTrue("Expected strained whisper <= 0.78 at 20%, got $at20", at20 in 0.70f..0.78f)
        assertTrue("Expected collapse peak >= 0.82 below 20%, got $at10", at10 >= 0.82f)
        assertEquals(1.0f, at0, 0.001f)
    }

    @Test
    fun `ambient drone synthesizer blends procedural low-frequency whispers governed by music volume and mute`() {
        val baseSynth = com.example.engine.AmbientDroneSynthesizer(sampleRate = 22050)
        val whisperSynth = com.example.engine.AmbientDroneSynthesizer(sampleRate = 22050)
        baseSynth.setProfile(AmbientTrackProfile.VOID_MENU)
        whisperSynth.setProfile(AmbientTrackProfile.VOID_MENU)
        baseSynth.setMusicVolume(0.85f)
        whisperSynth.setMusicVolume(0.85f)
        baseSynth.setWhisperIntensity(0f)
        whisperSynth.setWhisperIntensity(1.0f)

        val baseBuf = ShortArray(1024)
        val whisperBuf = ShortArray(1024)
        repeat(45) {
            baseSynth.renderBuffer(baseBuf)
            whisperSynth.renderBuffer(whisperBuf)
        }

        assertEquals(0f, baseSynth.currentSmoothedWhisperIntensity, 0.001f)
        assertTrue(
            "Smoothed whisper intensity should ramp near 1.0 (got ${whisperSynth.currentSmoothedWhisperIntensity})",
            whisperSynth.currentSmoothedWhisperIntensity > 0.85f
        )

        var maxDelta = 0
        for (i in baseBuf.indices) {
            val delta = kotlin.math.abs(whisperBuf[i].toInt() - baseBuf[i].toInt())
            if (delta > maxDelta) maxDelta = delta
        }
        assertTrue("Procedural whispers should noticeably modulate PCM output (maxDelta=$maxDelta)", maxDelta > 300)

        // Mute suppresses both ambient drone and whisper layer
        whisperSynth.setMuted(true)
        val mutedBuf = ShortArray(2048)
        repeat(8) { whisperSynth.renderBuffer(mutedBuf) }
        val peakMuted = mutedBuf.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Muting must silence whisper layer too (peak=$peakMuted)", peakMuted < 20)
    }

    @Test
    fun `game viewmodel syncs whisper intensity dynamically with mutation stability and stabilization`() {
        val vm = com.example.viewmodel.GameViewModel()
        assertEquals(0f, vm.uiState.value.audioState.whisperIntensity, 0.001f)

        vm.startNewGame(Archetype.IRON_DESERTER)
        assertEquals(0f, vm.uiState.value.audioState.whisperIntensity, 0.001f)
        assertFalse(vm.uiState.value.audioState.isWhispersActive)

        val player = vm.uiState.value.player
        player.biomass = 120
        player.scrap = 120
        player.sanity = 32
        player.corruption = 45
        player.activeMutations.clear()

        val eye = MutationCatalog.allMutations.first { it.id == "mut_abyssal_eye" }
        val piston = MutationCatalog.allMutations.first { it.id == "mut_hydraulic_piston" }
        val bloodSigil = MutationCatalog.allMutations.first { it.id == "mut_blood_inscription" }

        vm.acquireMutation(eye, deductCosts = false)
        vm.acquireMutation(piston, deductCosts = false)
        val midWhisper = vm.uiState.value.audioState.whisperIntensity
        assertTrue("Strained/unstable organism should activate whispers (got $midWhisper)", midWhisper > 0.25f)
        assertTrue(vm.uiState.value.audioState.isWhispersActive)

        // Crossing into < 20% stability pushes whisper intensity to collapse peak (>= 0.82)
        vm.acquireMutation(bloodSigil, deductCosts = false)
        val peakWhisper = vm.uiState.value.audioState.whisperIntensity
        assertTrue("Expected collapse-tier whisper intensity >= 0.82, got $peakWhisper", peakWhisper >= 0.82f)

        // Stabilizing reduces whisper intensity promptly
        vm.stabilizeMutations()
        val afterStabilize = vm.uiState.value.audioState.whisperIntensity
        assertTrue("Expected whispers to subside after stabilization ($afterStabilize < $peakWhisper)", afterStabilize < peakWhisper)
    }

    @Test
    fun `synergy graph detects branch links, paired trait combos, and conflict warnings across focus modes`() {
        val vm = com.example.viewmodel.GameViewModel()
        vm.startNewGame(Archetype.IRON_DESERTER)
        val player = vm.uiState.value.player.apply {
            activeMutations.clear()
            biomass = 100
            scrap = 100
            sanity = 80
            corruption = 0
        }

        val eye = MutationCatalog.allMutations.first { it.id == "mut_abyssal_eye" }
        val acidGlands = MutationCatalog.allMutations.first { it.id == "mut_acid_glands" }
        val siphonTendrils = MutationCatalog.allMutations.first { it.id == "mut_siphon_tendrils" }
        val bloodSigil = MutationCatalog.allMutations.first { it.id == "mut_blood_inscription" }
        val pistonArm = MutationCatalog.allMutations.first { it.id == "mut_hydraulic_piston" }

        // Equip Flesh HEAD (eye) + Flesh LEGS (acidGlands) -> active branch resonance + paired combo "Токсичний Погляд"
        player.activeMutations.add(eye.copy(isAcquired = true))
        player.activeMutations.add(acidGlands.copy(isAcquired = true))

        val baselineGraph = com.example.engine.EvolutionEngine.analyzeSynergyLinks(player, EvolutionFocusTarget.None)
        assertTrue(baselineGraph.links.any { it.kind == SynergyLinkKind.BRANCH_RESONANCE && it.state == SynergyLinkState.ACTIVE })
        assertTrue(baselineGraph.links.any { it.kind == SynergyLinkKind.TRAIT_COMBO && it.label == "Токсичний Погляд" })

        // Focusing a compatible Flesh card (siphonTendrils) lights up PREVIEW branch links to both HEAD & LEGS
        val previewFlesh = com.example.engine.EvolutionEngine.analyzeSynergyLinks(
            player,
            EvolutionFocusTarget.SelectedMutation(siphonTendrils)
        )
        assertEquals(2, previewFlesh.links.count { it.kind == SynergyLinkKind.BRANCH_RESONANCE && it.state == SynergyLinkState.PREVIEW })
        assertTrue(MutationSlot.ARMS in previewFlesh.highlightedSlots)
        assertTrue(MutationSlot.HEAD in previewFlesh.highlightedSlots)
        assertTrue(MutationSlot.LEGS in previewFlesh.highlightedSlots)

        // Equipping siphonTendrils + previewing bloodSigil triggers cross-branch conflict AND paired combo "Кривавий Вампіризм"
        player.activeMutations.add(siphonTendrils.copy(isAcquired = true))
        val previewComboAndConflict = com.example.engine.EvolutionEngine.analyzeSynergyLinks(
            player,
            EvolutionFocusTarget.SelectedMutation(bloodSigil)
        )
        assertTrue("Expected Кривавий Вампіризм combo preview", "Кривавий Вампіризм" in previewComboAndConflict.previewComboTitles)
        assertTrue(previewComboAndConflict.links.any { it.kind == SynergyLinkKind.CONFLICT_WARNING })
        assertTrue(previewComboAndConflict.conflictAlerts.isNotEmpty())

        // Previewing pistonArm in occupied ARMS slot warns about breaking Flesh synergy
        val replaceHint = com.example.engine.EvolutionEngine.evaluateCandidateSynergyHint(player, pistonArm)
        assertTrue(replaceHint.breaksExistingSynergy)
        assertTrue(replaceHint.causesBranchConflict)
        assertNotNull(replaceHint.conflictNote)
    }

    @Test
    fun `synergy graph highlights matching slots on slot selection and branch badge click`() {
        val vm = com.example.viewmodel.GameViewModel()
        vm.startNewGame(Archetype.IRON_DESERTER)
        val player = vm.uiState.value.player.apply {
            activeMutations.clear()
        }

        val piston = MutationCatalog.allMutations.first { it.id == "mut_hydraulic_piston" }.copy(isAcquired = true)
        val smelter = MutationCatalog.allMutations.first { it.id == "mut_smelter_core" }.copy(isAcquired = true)
        val exo = MutationCatalog.allMutations.first { it.id == "mut_plated_exoskeleton" }.copy(isAcquired = true)
        player.activeMutations.addAll(listOf(piston, smelter, exo))

        val slotGraph = com.example.engine.EvolutionEngine.analyzeSynergyLinks(
            player,
            EvolutionFocusTarget.SelectedSlot(MutationSlot.ARMS)
        )
        assertTrue(MutationSlot.ARMS in slotGraph.highlightedSlots)
        assertTrue(MutationSlot.CORE in slotGraph.highlightedSlots)
        assertTrue("Шлаковий Гідроудар" in slotGraph.activeComboTitles)
        assertTrue(slotGraph.links.any { it.isFocused && it.kind == SynergyLinkKind.TRAIT_COMBO })

        val branchGraph = com.example.engine.EvolutionEngine.analyzeSynergyLinks(
            player,
            EvolutionFocusTarget.SelectedBranch(MutationCategory.IRON_CYBERNETICS)
        )
        assertEquals(setOf(MutationSlot.ARMS, MutationSlot.CORE, MutationSlot.TORSO), branchGraph.highlightedSlots)
        assertTrue(branchGraph.links.all { it.isFocused })
    }

    @Test
    fun `applyHarvestMutation syncs dynamic audio on resource salvage and triggers overheat pulse below 20 percent`() {
        val prevMuted = SoundSynthesizer.isMuted
        val prevVol = SoundSynthesizer.sfxVolume
        try {
            SoundSynthesizer.isMuted = false
            SoundSynthesizer.sfxVolume = 0.85f
            SoundSynthesizer.resetUiClickStatsForTest()

            val vm = com.example.viewmodel.GameViewModel()
            vm.startNewGame(Archetype.IRON_DESERTER)
            val player = vm.uiState.value.player
            player.sanity = 60
            player.corruption = 20
            player.activeMutations.clear()

            // 1. Resource salvage raises corruption & drops sanity -> whisperIntensity must sync immediately
            val beforeWhisper = vm.uiState.value.audioState.whisperIntensity
            val salvageOption = HarvestMutationOption(
                title = "Вичавити шлакову кров",
                subtitle = "+15 брухту, але спотворює",
                corruptionDelta = 35,
                sanityDelta = -20,
                bonusScrap = 15,
                isResourceSalvage = true
            )
            vm.applyHarvestMutation(salvageOption)
            val afterSalvageWhisper = vm.uiState.value.audioState.whisperIntensity
            assertTrue(
                "Resource salvage must sync whisper intensity (before=$beforeWhisper, after=$afterSalvageWhisper)",
                afterSalvageWhisper > beforeWhisper
            )
            assertFalse(com.example.engine.EvolutionEngine.isOverheated(vm.uiState.value.player))

            // 2. Harvest organ integration crossing < 20% stability triggers overheat pulse & peak whispers
            SoundSynthesizer.resetUiClickStatsForTest()
            val playerAfterSalvage = vm.uiState.value.player
            playerAfterSalvage.sanity = 28
            playerAfterSalvage.corruption = 55
            playerAfterSalvage.activeMutations.add(
                MutationCatalog.allMutations.first { it.id == "mut_abyssal_eye" }.copy(tier = 2, isAcquired = true)
            )
            assertFalse(com.example.engine.EvolutionEngine.isOverheated(playerAfterSalvage))

            val harvestOrgan = HarvestMutationOption(
                title = "Серце Титана",
                subtitle = "Орган Горнила",
                bonusMaxHp = 25,
                corruptionDelta = 25,
                sanityDelta = -10,
                slot = MutationSlot.CORE,
                category = MutationCategory.OCCULT_SIGIL,
                trait = EvolutionTrait.TITAN_CORE,
                isResourceSalvage = false
            )
            vm.applyHarvestMutation(harvestOrgan)
            assertTrue(com.example.engine.EvolutionEngine.isOverheated(vm.uiState.value.player))
            assertEquals(1, SoundSynthesizer.overheatPulseCount)
            assertTrue(vm.uiState.value.audioState.whisperIntensity >= 0.82f)
        } finally {
            SoundSynthesizer.isMuted = prevMuted
            SoundSynthesizer.sfxVolume = prevVol
            SoundSynthesizer.resetUiClickStatsForTest()
        }
    }

    @Test
    fun `overheat fractures scale progressively from 19 down to 0 percent and clear cleanly at 20 percent`() {
        assertEquals(0f, com.example.engine.EvolutionEngine.overheatSeverityForStability(100), 0.0001f)
        assertEquals(0f, com.example.engine.EvolutionEngine.overheatSeverityForStability(20), 0.0001f)
        assertTrue(com.example.engine.OverheatFractureCatalog.activeScreenBranches(0f).isEmpty())
        assertEquals(0f, com.example.engine.OverheatFractureCatalog.crackReachFraction(0f), 0.0001f)

        val sev19 = com.example.engine.EvolutionEngine.overheatSeverityForStability(19)
        val sev10 = com.example.engine.EvolutionEngine.overheatSeverityForStability(10)
        val sev0 = com.example.engine.EvolutionEngine.overheatSeverityForStability(0)

        assertTrue("Expected positive severity at 19%, got $sev19", sev19 in 0.20f..0.30f)
        assertTrue("Expected higher severity at 10% ($sev10) > 19% ($sev19)", sev10 > sev19)
        assertEquals(1.0f, sev0, 0.0001f)

        val branches19 = com.example.engine.OverheatFractureCatalog.activeScreenBranches(sev19)
        val branches10 = com.example.engine.OverheatFractureCatalog.activeScreenBranches(sev10)
        val branches0 = com.example.engine.OverheatFractureCatalog.activeScreenBranches(sev0)

        assertEquals(4, branches19.size)
        assertTrue("Expected more active cracks at 10% (${branches10.size} > ${branches19.size})", branches10.size > branches19.size)
        assertEquals(14, branches0.size)

        // All 5 slots provide valid multi-point fracture geometry
        MutationSlot.entries.forEach { slot ->
            val slotCracks = com.example.engine.OverheatFractureCatalog.slotFractureBranches(slot)
            assertTrue("Slot $slot should have >= 3 crack branches", slotCracks.size >= 3)
            slotCracks.forEach { b ->
                val halfClip = com.example.engine.OverheatFractureCatalog.clippedPolyline(b.points, 0.5f)
                assertTrue(halfClip.size >= 2)
            }
        }
    }

    @Test
    fun `overheat sins accumulate across overheated turns and mutation overloads, cool down above 20 percent, and purify via essence`() {
        val prevMuted = SoundSynthesizer.isMuted
        try {
            SoundSynthesizer.isMuted = true
            val vm = com.example.viewmodel.GameViewModel()
            vm.startNewGame(Archetype.IRON_DESERTER)
            val player = vm.uiState.value.player
            player.activeMutations.clear()
            player.activeSins.clear()
            player.overheatPressure = 0

            // Stabilize stats baseline
            player.armor = 5
            player.sanity = 80
            player.corruption = 0
            com.example.engine.EvolutionEngine.recalculatePlayerStats(player)
            val baselineMaxHp = player.maxHp
            val baselineAttack = player.totalAttackPower()
            val baselineArmor = player.totalArmor()
            val baselineFov = player.fovRadius
            val baselineMaxAp = player.maxAp

            // Put player into overheat (< 20% stability: 100 - 55 - 30 = 15%)
            player.sanity = 0
            player.corruption = 100
            assertTrue(com.example.engine.EvolutionEngine.isOverheated(player))

            // 1. Two overheated turns build +35 + +35 = 70 pressure (no sin yet)
            val t1 = com.example.engine.EvolutionEngine.progressOverheatSinsOnTurn(player, 1)
            assertEquals(35, t1.newPressure)
            assertNull(t1.engravedSin)

            val t2 = com.example.engine.EvolutionEngine.progressOverheatSinsOnTurn(player, 2)
            assertEquals(70, t2.newPressure)
            assertNull(t2.engravedSin)

            // 2. Acquiring another mutation while already overheated adds +50 -> 120 -> engraves Sin #1 with 20 remainder
            val eye = MutationCatalog.allMutations.first { it.id == "mut_abyssal_eye" }
            vm.acquireMutation(eye, deductCosts = false)
            assertEquals(1, vm.uiState.value.player.activeSins.size)
            assertEquals(20, vm.uiState.value.player.overheatPressure)
            // HEAD is occupied by eye, so tryEngraveNextSin prefers AVARICE (HEAD)
            assertEquals(EvolutionSinType.AVARICE, vm.uiState.value.player.activeSins.first().type)
            assertEquals(90, vm.uiState.value.player.maxSanity)

            // 3. Stabilize back above 20% -> turn progression cools pressure by 20 down to 0
            player.corruption = 0
            player.sanity = 80
            assertFalse(com.example.engine.EvolutionEngine.isOverheated(player))
            val coolOutcome = com.example.engine.EvolutionEngine.progressOverheatSinsOnTurn(player, 3)
            assertEquals(0, coolOutcome.newPressure)

            // 4. Verify all 5 Sin stat debuffs and purification via Essence + Biomass + Scrap
            player.activeMutations.clear()
            player.activeSins.clear()
            EvolutionSinType.entries.forEachIndexed { idx, sin ->
                player.activeSins.add(EvolutionSin(sin, engravedTurn = idx + 1))
            }
            com.example.engine.EvolutionEngine.recalculatePlayerStats(player)
            val stabilityBeforePurify = com.example.engine.EvolutionEngine.evaluateStabilityScoreOnly(player)
            assertEquals(baselineMaxHp - 15, player.maxHp)
            assertEquals(baselineAttack - 3, player.totalAttackPower())
            assertEquals(baselineArmor - 3, player.totalArmor())
            assertEquals((baselineFov - 2).coerceAtLeast(3), player.fovRadius)
            assertEquals((baselineMaxAp - 1).coerceAtLeast(1), player.maxAp)
            assertEquals(90, player.maxSanity)

            // Salvage occult organ grants +3 Essence; ensure enough resources to purify DECAY
            player.essence = 2
            player.biomass = 20
            player.scrap = 20
            val occultOrgan = HarvestedOrgan(
                id = "test_occult_organ",
                name = "Осколок Безодні",
                subtitle = "Окультний трофей",
                enemyTitle = "Титан Горнила",
                sourceArchetype = EnemyArchetype.CRUCIBLE_TITAN,
                slot = MutationSlot.CORE,
                category = MutationCategory.OCCULT_SIGIL,
                trait = EvolutionTrait.TITAN_CORE,
                salvageBiomass = 4,
                salvageScrap = 4
            )
            player.harvestedOrgans.add(occultOrgan)
            vm.salvageBioBankOrgan(occultOrgan.id)
            assertEquals(5, vm.uiState.value.player.essence)

            // Purify DECAY (-1 AP, -5% stability)
            vm.purifySin(EvolutionSinType.DECAY)
            val purifiedPlayer = vm.uiState.value.player
            assertFalse(purifiedPlayer.activeSins.any { it.type == EvolutionSinType.DECAY })
            assertEquals(0, purifiedPlayer.essence)
            assertEquals(baselineMaxAp, purifiedPlayer.maxAp)
            val stabilityAfterPurify = com.example.engine.EvolutionEngine.evaluateStabilityScoreOnly(purifiedPlayer)
            assertEquals(stabilityBeforePurify + 5, stabilityAfterPurify)
        } finally {
            SoundSynthesizer.isMuted = prevMuted
        }
    }

    @Test
    fun `defeated enemies auto-drop essence and harvest salvage grants bonus essence`() {
        val prevMuted = SoundSynthesizer.isMuted
        try {
            SoundSynthesizer.isMuted = true
            val vm = com.example.viewmodel.GameViewModel()
            vm.startNewGame(Archetype.IRON_DESERTER)
            val floor = vm.currentDungeon!!
            val player = vm.uiState.value.player
            player.essence = 0

            val targetPos = GridPos(player.pos.x + 1, player.pos.y)
            floor.tiles[targetPos.x][targetPos.y].type = TileType.FLOOR
            val cultist = Enemy(
                id = "essence_cultist",
                archetype = EnemyArchetype.CHTHONIC_CULTIST,
                pos = targetPos,
                currentHp = 2,
                maxHp = 26,
                armor = 0
            )
            floor.enemies.clear()
            floor.enemies.add(cultist)
            floor.props.clear()

            // Killing CHTHONIC_CULTIST grants +2 Essence immediately and sets pendingHarvest
            vm.executeAttack(cultist, targetPos, SkillCatalog.strikeHeavy)
            assertTrue(cultist.isDead)
            assertEquals(2, vm.uiState.value.player.essence)
            assertNotNull(vm.uiState.value.pendingHarvest)

            // Picking Cultist resource salvage adds +3 bonus Essence -> 5 total
            val salvageOpt = vm.uiState.value.pendingHarvest!!.options.first { it.isResourceSalvage }
            assertEquals(3, salvageOpt.bonusEssence)
            vm.applyHarvestMutation(salvageOpt)
            assertEquals(5, vm.uiState.value.player.essence)
        } finally {
            SoundSynthesizer.isMuted = prevMuted
        }
    }

    @Test
    fun `procedural dungeon spawns rare essence crystals and interactive altars and chests yield essence once`() {
        val prevMuted = SoundSynthesizer.isMuted
        try {
            SoundSynthesizer.isMuted = true
            // Verify procedural floors consistently spawn >= 1 Essence crystal
            val floor1 = DungeonGenerator.generateFloor(1, seed = 42L)
            val crystalTiles = floor1.tiles.flatten().filter { it.essenceLoot > 0 }
            assertTrue("Expected at least 1 Essence crystal on procedural floor", crystalTiles.isNotEmpty())
            assertTrue(crystalTiles.all { it.isWalkable })

            val vm = com.example.viewmodel.GameViewModel()
            vm.startNewGame(Archetype.IRON_DESERTER)
            val dungeon = vm.currentDungeon!!
            val player = vm.uiState.value.player
            player.essence = 0
            player.currentAp = 10

            // Place a crystal adjacent to player and step onto it
            val crystalPos = GridPos(player.pos.x + 1, player.pos.y)
            dungeon.tiles[crystalPos.x][crystalPos.y].type = TileType.FLOOR
            dungeon.tiles[crystalPos.x][crystalPos.y].essenceLoot = 2
            dungeon.enemies.clear()
            dungeon.props.clear()

            vm.movePlayer(1, 0)
            assertEquals(2, vm.uiState.value.player.essence)
            assertEquals(0, dungeon.tiles[crystalPos.x][crystalPos.y].essenceLoot)

            // Place an adjacent CHTHONIC_ALTAR and tap it -> +3 Essence once
            val altarPos = GridPos(crystalPos.x + 1, crystalPos.y)
            dungeon.tiles[altarPos.x][altarPos.y].type = TileType.CHTHONIC_ALTAR
            dungeon.tiles[altarPos.x][altarPos.y].isSpecialLooted = false
            vm.handleTileClick(altarPos)
            assertEquals(5, vm.uiState.value.player.essence)
            assertTrue(dungeon.tiles[altarPos.x][altarPos.y].isSpecialLooted)

            // Tapping already looted altar does not double-grant
            vm.handleTileClick(altarPos)
            assertEquals(5, vm.uiState.value.player.essence)

            // Place an adjacent RELIC_CHEST and bump into it -> +2 Essence + scrap/biomass once
            val chestPos = GridPos(crystalPos.x, crystalPos.y + 1)
            dungeon.tiles[chestPos.x][chestPos.y].type = TileType.RELIC_CHEST
            dungeon.tiles[chestPos.x][chestPos.y].isSpecialLooted = false
            val prevScrap = vm.uiState.value.player.scrap
            vm.movePlayer(0, 1)
            assertEquals(7, vm.uiState.value.player.essence)
            assertTrue(vm.uiState.value.player.scrap > prevScrap)
            assertTrue(dungeon.tiles[chestPos.x][chestPos.y].isSpecialLooted)
        } finally {
            SoundSynthesizer.isMuted = prevMuted
        }
    } 
    @Test
    fun `end turn advances the clock once and engraves overheat sin on the completed turn`() {
        val previousMuted = SoundSynthesizer.isMuted
        try {
            SoundSynthesizer.isMuted = true
            val vm = com.example.viewmodel.GameViewModel()
            vm.startNewGame(Archetype.IRON_DESERTER)
            val dungeon = vm.currentDungeon!!
            dungeon.enemies.clear()
            dungeon.props.clear()

            val player = vm.uiState.value.player
            player.sanity = 0
            player.corruption = player.maxCorruption
            player.overheatPressure = 70
            assertTrue(com.example.engine.EvolutionEngine.isOverheated(player))

            vm.endTurn()

            val state = vm.uiState.value
            assertEquals("One completed turn must advance the clock exactly once", 1, state.turnCount)
            assertEquals(1, state.player.activeSins.size)
            assertEquals("The sin must record the actual completed turn", 1, state.player.activeSins.single().engravedTurn)
            assertEquals(5, state.player.overheatPressure)
        } finally {
            SoundSynthesizer.isMuted = previousMuted
        }
    }

    @Test
    fun `every generated floor has at least one reachable essence crystal across seeds`() {
        for (floorNumber in 1..3) {
            for (seed in 0L until 24L) {
                val floor = DungeonGenerator.generateFloor(floorNumber, seed = seed)
                val crystals = floor.tiles.flatten().filter { it.essenceLoot > 0 }
                assertTrue(
                    "Expected Essence on floor $floorNumber with seed $seed",
                    crystals.isNotEmpty()
                )
                assertTrue(
                    "Essence must be placed on walkable tiles",
                    crystals.all { it.isWalkable }
                )
                assertTrue(
                    "Essence crystal count must stay within the configured cap",
                    crystals.size <= 2
                )
            }
        }
    }

}



