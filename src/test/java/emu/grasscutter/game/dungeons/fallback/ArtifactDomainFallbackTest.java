package emu.grasscutter.game.dungeons.fallback;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.dungeons.enums.DungeonSubType;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.gadget.GadgetRewardStatue;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.utils.JsonUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(ServerResourceFixture.class)
final class ArtifactDomainFallbackTest {
    @BeforeAll
    static void initializeLua() throws Exception {
        ScriptLoader.init();
    }

    @Test
    void usesTheAdvertisedArenaForRemappedArtifactDomains() {
        for (int tier = 0; tier < 4; tier++) {
            assertArena(40810 + tier, 40506);
            assertArena(40820 + tier, 40754 + tier);
            assertArena(40824 + tier, 40754 + tier);
            assertArena(40828 + tier, 40754 + tier);
            assertFalse(DomainDungeonHelper.usesRemappedArtifactArena(dungeon(40792 + tier)));
        }
        assertFalse(DomainDungeonHelper.usesRemappedArtifactArena(
                JsonUtils.decode("{sceneId:40828,subType:'DUNGEON_SUB_WEAPON'}", DungeonData.class)));
    }

    @Test
    void thornyCrownAndDerelictDockUseTheirTierSpecificLineups() {
        assertArrayEquals(new int[] {21020201, 21020201, 21040201}, lineup(4687));
        assertArrayEquals(new int[] {21020501}, lineup(4688));
        assertArrayEquals(new int[] {24030201}, lineup(4689));
        assertArrayEquals(new int[] {24110101, 24110101}, lineup(4690));
        assertArrayEquals(new int[] {26250101, 26250101, 26250101, 26250101, 26250101, 26250201}, lineup(5022));
        assertArrayEquals(new int[] {25502401, 25502401, 25504301, 25505301, 25505301, 25511101}, lineup(5023));
        assertArrayEquals(new int[] {25502401, 25502401, 25511101, 25511201, 25511201, 25511101}, lineup(5024));
        assertArrayEquals(new int[] {26290101}, lineup(5025));
    }

    @Test
    void fontaineUsesThePetrifiedTreePlatformBehindTheArena() {
        var position = ArtifactDomainFallback.rewardPosition(40783);
        assertEquals(0, position.getX());
        assertEquals(8.780f, position.getY());
        assertEquals(-46.300f, position.getZ());
    }

    @Test
    void theSanctumUsesTheFireStatueWithoutChangingTheOtherNatlanDomain() {
        for (int scene = 40792; scene <= 40795; scene++) {
            assertEquals(70340012, ArtifactDomainFallback.rewardStatueId(scene));
        }
        assertEquals(70340014, ArtifactDomainFallback.rewardStatueId(40799));
    }

    @Test
    void nodKraiAndSnezhnayaUseDungeonSpecificEnemies() {
        assertArrayEquals(new int[] {22130101, 22130201}, lineup(4667));
        assertArrayEquals(new int[] {22131001}, lineup(4668));
        assertArrayEquals(new int[] {23074101, 23074101, 23080301, 23080301, 23079101, 23080501, 23080501},
                lineup(4685));
        assertArrayEquals(new int[] {22140101, 22140101, 22140101, 22140101, 22140101, 22140101}, lineup(4686));
        assertArrayEquals(new int[] {25131301, 25131301, 25131301, 25131301}, lineup(4703));
        assertArrayEquals(new int[] {25135001, 25135001, 25135001, 26310301, 26310301}, lineup(4704));
        assertArrayEquals(new int[] {26310201, 26310301, 26310401}, lineup(4705));
        assertArrayEquals(new int[] {25135001, 25135101, 26310401, 26310101}, lineup(4706));
    }

    private static int[] lineup(int dungeonId) {
        var dungeon = JsonUtils.decode("{id:%d}".formatted(dungeonId), DungeonData.class);
        return ArtifactDomainFallback.monsterOrder(dungeon);
    }

    @ParameterizedTest
    @CsvSource({"40795,5021,70340012,72.208,443.705,3", "40799,5025,70340014,52.744,445.922,1"})
    void aMissingNatlanGroupProvidesTheStartKeyAndActivatesTheReward(
            int sceneId, int dungeonId, int treeId, float exitY, float exitZ, int monsterCount) {
        int combatGroupId = (200000 + sceneId) * 1000 + 1;
        int rewardGroupId = combatGroupId + 3;
        int keyConfigId = 9001;
        int monsterId = dungeonId == 5025 ? 26290101 : 24010101;
        var dungeonData = new DungeonData() {
            @Override public int getId() { return dungeonId; }
            @Override public int getSceneId() { return sceneId; }
            @Override public DungeonSubType getSubType() { return DungeonSubType.DUNGEON_SUB_RELIQUARY; }
            @Override public Position getStartPosition() { return new Position(500, 50.113f, 510); }
            @Override public int getShowLevel() { return 90; }
            @Override public int[] getPreviewMonsterList() { return new int[] {monsterId}; }
        };
        var gadgets = GameData.getGadgetDataMap();
        var monsters = GameData.getMonsterDataMap();
        var oldCombat = GameData.getConfigGlobalCombat();
        var oldKey = gadgets.put(70360010, JsonUtils.decode("{id:70360010,type:'Worktop'}", GadgetData.class));
        var oldTree = gadgets.put(treeId, JsonUtils.decode("{id:%d,type:'RewardStatue'}".formatted(treeId),
                GadgetData.class));
        var oldMonster = monsters.put(monsterId, JsonUtils.decode(
                "{id:%d,hpBase:100,affix:[],propGrowCurves:[]}".formatted(monsterId), MonsterData.class));
        var points = GameData.getScenePointEntryMap();
        int exitKey = (sceneId << 16) + 1;
        var exit = JsonUtils.decode("{id:1,$type:'DungeonQuitPoint',pos:{x:500,y:%s,z:%s}}"
                .formatted(exitY, exitZ), PointData.class);
        var oldExit = points.put(exitKey, new ScenePointEntry(sceneId, exit));
        var world = TestWorld.create(new TestWorld.TestPlayer());
        var scene = new TestWorld.TestScene(world, sceneId, SceneType.SCENE_DUNGEON);
        scene.setDungeonManager(new DungeonManager(scene, dungeonData));
        try {
            int[] wave = java.util.stream.IntStream.range(1001, 1001 + monsterCount).toArray();
            assertTrue(ArtifactDomainFallback.prepare(
                    scene, dungeonData, combatGroupId, rewardGroupId, keyConfigId, 7, new int[][] {wave}));
            var key = assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(keyConfigId, combatGroupId));
            var tree = assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(4001, rewardGroupId));
            assertTrue(assertInstanceOf(GadgetWorktop.class, key.getContent()).getWorktopOptions().contains(7));
            assertEquals(500, key.getPosition().getX());
            assertEquals(500, key.getPosition().getZ());
            assertEquals(exitY - (sceneId == 40795 ? 2.35f : 3.1f), tree.getPosition().getY(), 0.001f);
            assertEquals(exitZ + (sceneId == 40795 ? 14.65f : 10), tree.getPosition().getZ(), 0.001f);
            assertNull(scene.getEntityByConfigId(4002, rewardGroupId));
            assertFalse(tree.isInteractEnabled());
            assertTrue(MissingDomainFallbackManager.handleSelectWorktopOption(scene, key, 7));
            assertTrue(scene.getChallenge().inProgress());
            assertEquals(monsterCount, scene.getChallenge().getGoal());
            assertNull(scene.getEntityById(key.getId()));
            var monster = assertInstanceOf(EntityMonster.class, scene.getEntityByConfigId(1001, combatGroupId));
            assertEquals(monsterId, monster.getMonsterData().getId());
            assertEquals(90, monster.getLevel());
            assertTrue(MissingDomainFallbackManager.handleSelectWorktopOption(scene, key, 7));
            assertSame(monster, scene.getEntityByConfigId(1001, combatGroupId));
            for (int configId : wave) {
                scene.getChallenge().onMonsterDeath(
                        assertInstanceOf(EntityMonster.class, scene.getEntityByConfigId(configId, combatGroupId)));
            }
            assertTrue(scene.getChallenge().isSuccess());
            assertTrue(tree.isInteractEnabled());
            assertEquals(401, tree.getState());
            assertInstanceOf(GadgetRewardStatue.class, tree.getContent());
        } finally {
            if (oldKey == null) gadgets.remove(70360010);
            else gadgets.put(70360010, oldKey);
            if (oldTree == null) gadgets.remove(treeId);
            else gadgets.put(treeId, oldTree);
            if (oldMonster == null) monsters.remove(monsterId);
            else monsters.put(monsterId, oldMonster);
            if (oldExit == null) points.remove(exitKey);
            else points.put(exitKey, oldExit);
            GameData.setConfigGlobalCombat(oldCombat);
        }
    }

    private static void assertArena(int dungeonScene, int clientScene) {
        assertTrue(DomainDungeonHelper.usesRemappedArtifactArena(dungeon(dungeonScene)));
        assertEquals(clientScene, DomainDungeonHelper.resolveClientSceneId(dungeonScene));
    }

    private static DungeonData dungeon(int sceneId) {
        return JsonUtils.decode("{sceneId:%d,subType:'DUNGEON_SUB_RELIQUARY'}".formatted(sceneId), DungeonData.class);
    }
}
