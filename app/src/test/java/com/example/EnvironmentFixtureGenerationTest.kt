package com.example

import com.example.engine.DungeonGenerator
import com.example.model.ElectricalWallFixture
import com.example.model.TilesetBiome
import com.example.model.TileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvironmentFixtureGenerationTest {

    @Test
    fun electricalFixturesAreVisualOnlyAndAppearOnlyOnSteelWallFacades() {
        var foundSteelFixture = false

        for (seed in 0L..15L) {
            val steel = DungeonGenerator.generateFloor(floorNumber = 2, seed = seed)
            val fixtures = steel.tiles.flatMap { column ->
                column.filter { it.electricalFixture != ElectricalWallFixture.NONE }
            }

            if (fixtures.isNotEmpty()) foundSteelFixture = true

            fixtures.forEach { tile ->
                assertEquals(TilesetBiome.STEEL, tile.biome)
                assertTrue(tile.type == TileType.WALL || tile.type == TileType.IRON_WALL)
                assertTrue(tile.hasWallPipe)
                assertTrue(tile.wallFrontFace)
                assertFalse(tile.isWalkable)
            }
        }

        assertTrue("Expected at least one electric wall fixture across the seed sweep", foundSteelFixture)

        // A fixed seed must reproduce the exact same visual fixture layout.
        val first = DungeonGenerator.generateFloor(floorNumber = 2, seed = 7L)
        val repeated = DungeonGenerator.generateFloor(floorNumber = 2, seed = 7L)
        val firstLayout = first.tiles.map { column -> column.map { it.electricalFixture } }
        val repeatedLayout = repeated.tiles.map { column -> column.map { it.electricalFixture } }
        assertEquals(firstLayout, repeatedLayout)

        for (floorNumber in listOf(1, 3)) {
            val floor = DungeonGenerator.generateFloor(floorNumber = floorNumber, seed = 17L)
            assertTrue(
                floor.tiles.all { column ->
                    column.all { it.electricalFixture == ElectricalWallFixture.NONE }
                }
            )
        }
    }
}
