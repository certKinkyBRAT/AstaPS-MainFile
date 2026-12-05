package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

final class WorldBossEncounterTest {
    @Test
    void lockedBossSuitesResolveToTheirAuthoredFights() {
        assertEquals(1, WorldBossSpawnHelper.selectEncounterSuite(133008657, 0));
        assertEquals(1, WorldBossSpawnHelper.selectEncounterSuite(133008657, 2));
        assertEquals(1, WorldBossSpawnHelper.selectEncounterSuite(133008657, 3));
        assertEquals(2, WorldBossSpawnHelper.selectEncounterSuite(155005095, 1));
        assertEquals(0, WorldBossSpawnHelper.selectEncounterSuite(133102769, 0));
        assertEquals(2, WorldBossSpawnHelper.selectEncounterSuite(133212378, 2));
    }

    @Test
    void unsupportedBossIntroPosesChangeOnlyForTheMatchingEncounter() {
        assertEquals(0, WorldBossSpawnHelper.resolveEncounterPose(133705121, 26310501, 1));
        assertEquals(201, WorldBossSpawnHelper.resolveEncounterPose(133607102, 24100101, 223));
        assertTrue(WorldBossSpawnHelper.isQuestOnlyArenaGadget(133607102, 70220229));
        assertFalse(WorldBossSpawnHelper.isQuestOnlyArenaGadget(133607103, 70220229));
        assertEquals(1, WorldBossSpawnHelper.resolveEncounterPose(133212378, 25090101, 1));
        assertEquals(1, WorldBossSpawnHelper.selectEncounterSuite(133222181, 2));
        assertEquals(26020201, WorldBossSpawnHelper.resolveEncounterMonster(133104394, 25520101));
        assertEquals(25520101, WorldBossSpawnHelper.resolveEncounterMonster(133509493, 25520101));
        assertTrue(WorldBossSpawnHelper.isBaptistForm(22100201));
        assertTrue(WorldBossSpawnHelper.isPrimoGeovishapForm(26050401));
        assertTrue(WorldBossSpawnHelper.isKnuckleArenaBird(133607102, 24100202));
        assertFalse(WorldBossSpawnHelper.isKnuckleArenaBird(133607102, 24100103));
        assertEquals(24100103, WorldBossSpawnHelper.resolveEncounterMonster(133607102, 24100101));
        assertEquals(24100101, WorldBossSpawnHelper.resolveEncounterMonster(133607103, 24100101));
        assertTrue(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(
                3, 133212378, "Monster_Samurai_Ningyo_Alert"));
        assertFalse(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(
                3, 133212377, "Monster_Samurai_Ningyo_Alert"));
        assertTrue(WorldBossSpawnHelper.isOceanidPlatform(133102769, 70380017));
        assertFalse(WorldBossSpawnHelper.isOceanidPlatform(133102770, 70380017));
        assertEquals(1, WorldBossSpawnHelper.resolveEncounterPose(999999999, 25090101, 1));
        assertEquals(201, WorldBossSpawnHelper.resolveEncounterPose(133212378, 25090101, 201));
    }

    @Test
    void bossHpScalesOnlyAtTheRequestedWorldLevels() {
        assertEquals(1, WorldBossSpawnHelper.bossHpMultiplier(6));
        assertEquals(4, WorldBossSpawnHelper.bossHpMultiplier(7));
        assertEquals(4, WorldBossSpawnHelper.bossHpMultiplier(8));
        assertEquals(7, WorldBossSpawnHelper.bossHpMultiplier(9));
    }

    @Test
    void theLionsIdleInvincibilityIsSeparateFromItsCombatProtection() {
        assertTrue(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(
                3, 133705121, "Chimera_Manticore_Free_Invincible"));
        assertFalse(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(
                3, 133705121, "Chimera_Manticore_Shield"));
        assertFalse(WorldBossSpawnHelper.isUnsupportedBossIntroModifier(
                3, 133705120, "Chimera_Manticore_Free_Invincible"));
    }

    @Test
    void textFallbackUsesTheFlowerRatherThanTheFirstGadgetInTheArena() {
        String lua = """
                gadgets = {
                    { config_id = 769001, gadget_id = 70380018, pos = { x = 1809, y = 195, z = 271 } },
                    { config_id = 769054, gadget_id = 70210106, pos = { x = 1787, y = 200, z = 271 },
                      drop_tag = "纯水精灵", boss_chest = {monster_config_id=769026,resin=40,life_time=600,take_num=100} }
                }
                """;
        var flower = WorldBossSpawnHelper.parseBossChestGadget(lua, 769026);

        assertNotNull(flower);
        assertEquals(769054, flower.config_id);
        assertEquals(70210106, flower.gadget_id);
        assertEquals(200f, flower.pos.getY());
        assertEquals(40, flower.boss_chest.resin);
        assertEquals("纯水精灵", flower.drop_tag);
    }
}
