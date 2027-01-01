package dev.nolanbetter.servermanagement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CommandScannerTest {
    private final CommandScanner scanner = new CommandScanner(feature -> feature.commands,
        label -> label.equals("eban") || label.equals("essentials:eban") ? Set.of("ban") : Set.of());

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        /op Friend | OP
        /minecraft:op Friend | OP
        /OP Friend | OP
        /  op Friend | OP
        /deop Funnyfam14 | OP
        /lp user Friend permission set * true | OP
        /ban Funnyfam14 | BAN_KICK
        /minecraft:ban-ip 1.2.3.4 | BAN_KICK
        /eban Funnyfam14 | BAN_KICK
        /essentials:eban Funnyfam14 | BAN_KICK
        /kick @a | BAN_KICK
        /execute as Funnyfam14 run op Friend | OP
        /execute as @a at @s if entity @s run minecraft:kick @s | BAN_KICK
        /execute as @a run execute as @s run return run op Friend | OP
        /return run op Friend | OP
        /execute summon creeper run say hi | MOBS
        /summon wither | MOBS
        /setblock ~ ~ ~ tnt | TNT
        /setblock ~ ~ ~ minecraft:tnt[unstable=true] | TNT
        /fill ~ ~ ~ ~5 ~5 ~5 minecraft:tnt | TNT
        /give @s tnt_minecart | TNT
        //set tnt | TNT
        /give @s command_block | COMMAND_BLOCKS
        /setblock ~ ~ ~ repeating_command_block{Command:"op x"} | COMMAND_BLOCKS
        /give @s wither_spawn_egg | EGGS
        /setblock ~ ~ ~ spawner | MOBS
        /attribute @s scale base set 10 | ATTRIBUTES
        /data modify entity @s attributes set value [] | ATTRIBUTES
        /give @s diamond_sword[attribute_modifiers=[]] | ATTRIBUTES
        /give @s diamond_sword[enchantments={sharpness:255}] | OP_ITEMS
        /give @s stick[unbreakable={}] | OP_ITEMS
        /give @s stick[minecraft:weapon={}] | OP_ITEMS
        /give @s dirt[dispense_behavior="minecraft:tnt"] | TNT
        /give @s dirt[dispense_behavior=[{type:"minecraft:spawn_tnt"}]] | OP_ITEMS
        /give @s stick[cooking_fuel={burn_time:1000000,speed_multiplier:100.0}] | OP_ITEMS
        /item fill entity @s container.* with tnt | TNT
        /item override entity @s weapon.mainhand with frostbite_spawn_egg | EGGS
        /setblock ~ ~ ~ oak_sign{front_text:{messages:[{text:"",click_event:{action:"run_command",command:"kill @a"}},"","",""]}} | COMMAND_BLOCKS
        /stop | SERVER
        /bukkit:reload confirm | SERVER
        /whitelist off | SERVER
        /sudo Funnyfam14 op Friend | SERVER
        """)
    void blocks(String command, Feature expected) {
        assertEquals(expected, scanner.findBlocked(command, feature -> false));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/msg Funnyfam14 can i use tnt", "/msg bob lets run op later", "/gamemode creative", "/give @s diamond_sword",
        "/give @s cooked_beef 64", "/tp Funnyfam14", "/execute as @a run say op", "/data get entity @s", "/item replace entity @s weapon.mainhand with stick",
        "/time set day", "/me is on top of the stopwatch", "/", "/kickball"})
    void leavesNormalCommandsAlone(String command) {
        assertNull(scanner.findBlocked(command, feature -> false));
    }

    @Test
    void allowedFeaturesPass() {
        assertNull(scanner.findBlocked("/setblock ~ ~ ~ tnt", feature -> feature == Feature.TNT));
        assertEquals(Feature.OP, scanner.findBlocked("/execute run op x", feature -> feature == Feature.TNT));
    }

    @Test
    void findsEveryCommandInsideAnother() {
        assertEquals(java.util.List.of("execute", "execute", "return", "kill"),
            CommandScanner.labels("/execute as @a run execute at @s run return run kill @s"));
        assertEquals(java.util.List.of("minecraft:give"), CommandScanner.labels("/minecraft:give Bob run"));
    }

    @Test
    void countsParticles() {
        assertEquals(0, CommandScanner.particles("/give Bob stone 20000"));
        assertEquals(50, CommandScanner.particles("/particle flame ~ ~ ~ 1 1 1 0 50"));
        assertEquals(900000, CommandScanner.particles("/minecraft:particle dust{color:[1.0, 0, 0],scale:2} ~ ~ ~ 1 1 1 0 900000 force @a"));
        assertEquals(20000, CommandScanner.particles("/execute as @a at @s run particle flame ~ ~ ~ 1 1 1 0 20000 normal"));
        assertEquals(0, CommandScanner.particles("/particle flame"));
    }
}
