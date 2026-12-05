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
        assertTrue(WorldBossSpawnHelper.isKnuckleStampingDevice(24100201));
        assertTrue(WorldBossSpawnHelper.isKnuckleStampingDevice(24100202));
        assertFalse(WorldBossSpawnHelper.isKnuckleStampingDevice(24100103));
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
    void bossHpUsesTheRebalancedWorldLevelTiers() {
        for (int level = 0; level <= 6; level++) {
            assertEquals(5, WorldBossSpawnHelper.bossHpMultiplier(level));
        }
        assertEquals(10, WorldBossSpawnHelper.bossHpMultiplier(7));
        assertEquals(25, WorldBossSpawnHelper.bossHpMultiplier(8));
        assertEquals(25, WorldBossSpawnHelper.bossHpMultiplier(9));
    }

    @Test
    void oceanidUsesTheCenterTileForAllFourNativeChallengeWorktops() {
        var original = new Position(1800f, 195.5f, 285f);
        for (int configId = 769062; configId <= 769065; configId++) {
            var position = WorldBossSpawnHelper.resolveOceanidGadgetPosition(
                    133102769, configId, 70360001, original);
            assertEquals(1788.556f, position.getX());
            assertEquals(200.94901f, position.getY(), 0.00002f);
            assertEquals(277.001f, position.getZ());
        }
        var tile = WorldBossSpawnHelper.resolveOceanidGadgetPosition(133102769, 769005, 70380016, original);
        assertEquals(195.49901f, tile.getY(), 0.00002f);
        assertEquals(200.54901f, tile.getY() + 5.05f, 0.00002f);
        assertTrue(WorldBossSpawnHelper.isQuestOnlyArenaGadget(133102112, 70360149));
        assertFalse(WorldBossSpawnHelper.isQuestOnlyArenaGadget(133102769, 70360149));
        assertEquals(195.5f, original.getY());
        assertSame(original, WorldBossSpawnHelper.resolveOceanidGadgetPosition(
                133102770, 769062, 70360001, original));
    }

    @Test
    void phantomGadgetsAreFilteredOnlyForTheirWorldBoss() {
        assertTrue(WorldBossSpawnHelper.isMaguuClientPhantom(3, 133212378, 25090101, 42509005));
        assertTrue(WorldBossSpawnHelper.isMaguuClientPhantom(3, 133212378, 25090101, 42509010));
        assertFalse(WorldBossSpawnHelper.isMaguuClientPhantom(3, 133212378, 25090101, 42509008));
        assertFalse(WorldBossSpawnHelper.isMaguuClientPhantom(3, 133212378, 25090103, 42509010));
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
    void knuckleDuckleReservesFiveDifferentDevicesAndFiveImpactsBreakTheWard() {
        var phase = new KnuckleDuckleCombat.Phase();
        assertEquals(3, phase.reserveSlot(3));
        assertEquals(-1, phase.reserveSlot(3));
        for (int slot : new int[] {0, 1, 2, 4}) assertEquals(slot, phase.reserveSlot(-1));
        assertEquals(-1, phase.reserveSlot(-1));
        for (int durability : new int[] {79, 58, 37, 16, 0}) {
            assertEquals(durability, phase.applyDeviceImpact());
        }
    }

    @Test
    void oceanidWaitsForBothNativeSpawnBatchesAndAdvancesOnceAfterTheirMimicsDie() {
        var wave = new OceanidCombat.WaveProgress();
        assertTrue(wave.beginBatch(3, 769005, 5, 8));
        wave.addMimic(11);
        assertFalse(wave.onMimicDeath(3, 11));
        assertFalse(wave.beginBatch(3, 769005, 5, 8));
        assertFalse(wave.beginBatch(3, 769009, 5, 8));
        assertTrue(wave.beginBatch(3, 769008, 5, 8));
        wave.addMimic(12);
        wave.addMimic(13);
        assertFalse(wave.onMimicDeath(3, 12));
        assertTrue(wave.onMimicDeath(3, 13));
        assertFalse(wave.onMimicDeath(3, 13));

        assertTrue(wave.beginBatch(4, 769005, 5, 5));
        wave.addMimic(21);
        assertFalse(wave.onMimicDeath(4, 13));
        assertFalse(wave.beginBatch(4, 769005, 5, 5));
        assertTrue(wave.onMimicDeath(4, 21));
    }

    @Test
    void oceanidCheckerUsesTheFiveAuthoredHpMilestones() {
        int[] checkerStates = {0, 203, 204, 901, 902, 903};
        float[] expected = {1f, 0.875f, 0.75f, 0.5f, 0.25f, 0f};
        for (int i = 0; i < checkerStates.length; i++) {
            assertEquals(expected[i], OceanidCombat.remainingHpRatio(checkerStates[i]));
        }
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
