package dev.nolanbetter.servermanagement.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CommandFenceTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        /kill @e | /kill @e[distance=0..]
        /give @a diamond 3 | /give @a[distance=0..] diamond 3
        /tp @s ~ ~5 ~ | /tp @s ~ ~5 ~
        /kill @e[type=cow] | /kill @e[distance=0..,type=cow]
        /kill @e[] | /kill @e[distance=0..]
        /kill @e[type=cow,distance=..5] | /kill @e[type=cow,distance=..5]
        /kill @e[nbt={Tags:["distance=1"]}] | /kill @e[distance=0..,nbt={Tags:["distance=1"]}]
        /execute as @a at @s run kill @n[type=pig] | /execute as @a[distance=0..] at @s run kill @n[distance=0..,type=pig]
        /tellraw @p {"selector":"@e"} | /tellraw @p[distance=0..] {"selector":"@e[distance=0..]"}
        /say mail me@example.com @everyone | /say mail me@example.com @everyone
        """)
    void keepsSelectorsInTheWorld(String typed, String limited) {
        assertEquals(limited, CommandFence.limitSelectors(typed));
    }

    @Test
    void findsPlayersAndWorldsThatAreElsewhere() {
        java.util.function.Function<String, String> elsewhere = word -> word.equalsIgnoreCase("Bob") || word.equals("minecraft:overworld") ? word : null;
        assertEquals("Bob", CommandFence.findOutside("/tp Bob", elsewhere));
        assertEquals("bob", CommandFence.findOutside("/execute as bob run kill @s", elsewhere));
        assertEquals("minecraft:overworld", CommandFence.findOutside("/execute in minecraft:overworld run setblock 0 0 0 stone", elsewhere));
        assertNull(CommandFence.findOutside("/give Bobby stone", elsewhere));
        assertNull(CommandFence.findOutside("/bob Steve", elsewhere)); // the command itself is not a player
    }
}
