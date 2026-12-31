package dev.nolanbetter.servermanagement.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.World.Environment;
import org.junit.jupiter.api.Test;

class MultiverseWorldsTest {
    @Test
    void readsTheNewestFormat() throws Exception {
        List<MultiverseWorlds.Entry> worlds = MultiverseWorlds.read("""
            minecraft:my_world:
              alias: '&aMy World'
              difficulty: hard
              gamemode: creative
              generator: ''
              spawn-location:
                ==: MVSpawnLocation
                x: 144.5
                y: 69.0
                z: -288.5
                pitch: 10.0
                yaw: 90.0
              read-only:
                environment: nether
                legacy-world-name: My_World
              version: 1.3
            """);
        assertEquals(List.of(new MultiverseWorlds.Entry("My_World", "My World", Environment.NETHER, GameMode.CREATIVE, Difficulty.HARD,
            null, "144.5 69.0 -288.5 90.0 10.0")), worlds);
    }

    @Test
    void readsOlderFilesWithLessInThem() throws Exception {
        List<MultiverseWorlds.Entry> worlds = MultiverseWorlds.read("""
            sky_castle:
              environment: normal
              gamemode: survival
              generator: VoidGen
            """);
        assertEquals("Sky Castle", worlds.getFirst().title());
        assertEquals("VoidGen", worlds.getFirst().generator());
        assertNull(worlds.getFirst().spawn());
    }
}
