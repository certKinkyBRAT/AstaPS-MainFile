package emu.grasscutter.game.dungeons.fallback;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.dungeon.DungeonPassConfigData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.DomainStatueClaimHelper;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.dungeons.DungeonSystem;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.gadget.GadgetRewardStatue;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.systems.TestPlayers;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.scheduler.ServerTaskScheduler;
import emu.grasscutter.utils.JsonUtils;
import java.util.Arrays;
import java.util.HashMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@ExtendWith(ServerResourceFixture.class)
final class MaterialDomainFallbackTest {
    @BeforeAll
    static void initializeLua() throws Exception {
        ScriptLoader.init();
    }

    @Test
    void everyTierUsesTheRightMaterialArena() {
        for (int tier = 0; tier < 4; tier++) {
            assertArena(40704 + tier, 40754 + tier, true);
            assertArena(40816 + tier, 40754 + tier, false);
            assertArena(40832 + tier, 40754 + tier, false);
            assertArena(40836 + tier, 40760 + tier, true);
        }
        assertFalse(DomainDungeonHelper.usesRemappedDomainArena(data(40767, true)));
        assertFalse(DomainDungeonHelper.usesRemappedDomainArena(data(40773, false)));
        assertNull(MaterialDomainFallback.encounterFor(data(40753, true)));
    }

    @ParameterizedTest
    @CsvSource({
        "40763,true,0,9,0,70340014,22110302,2",
        "40773,false,0,0,0,70340012,25010401,5",
        "40767,true,500,50.113,500,70340014,26270101,2",
        "40777,false,500,69.849,500,70340012,24090101,1",
        "40707,true,0,9.115,0,70340014,23079201,3",
        "40819,false,0,9.115,0,70340014,23085101,2",
        "40835,false,0,9.115,0,70340014,25133601,2",
        "40839,true,0,9.115,0,70340014,25138001,6"
    })
    void worktopStartsTheExpectedFightAndClearOpensTheTree(
            int sceneId, boolean talent, float x, float y, float z,
            int treeId, int firstMonster, int count) throws Exception {
        var data = JsonUtils.decode("{id:%d,sceneId:%d,showLevel:88,passCond:51,subType:'DUNGEON_SUB_%s'}"
                .formatted(sceneId, sceneId, talent ? "TALENT" : "WEAPON"), DungeonData.class);
        var encounter = MaterialDomainFallback.encounterFor(data);
        int combatGroup = (200000 + sceneId) * 1000 + 1;
        int rewardGroup = combatGroup + 3;
        int[] monsters = Arrays.stream(encounter.monsters()).flatMapToInt(Arrays::stream).toArray();
        var gadgetData = GameData.getGadgetDataMap();
        var monsterData = GameData.getMonsterDataMap();
        var oldMonsters = new HashMap<Integer, MonsterData>();
        var oldKey = gadgetData.put(70360010,
                JsonUtils.decode("{id:70360010,type:'Worktop'}", GadgetData.class));
        var oldTree = gadgetData.put(treeId,
                JsonUtils.decode("{id:%d,type:'RewardStatue'}".formatted(treeId), GadgetData.class));
        var oldCombat = GameData.getConfigGlobalCombat();
        var server = TestPlayers.server();
        var scheduler = new ServerTaskScheduler();
        setServerField(server, "scheduler", scheduler);
        setServerField(server, "dungeonSystem", new DungeonSystem(server));
        var host = new TestPlayers.TestPlayer(server, 3);
        var scene = new TestWorld.TestScene(new World(host), sceneId, SceneType.SCENE_DUNGEON);
        var rules = GameData.getDungeonPassConfigDataMap();
        var oldRule = rules.put(51, JsonUtils.decode("""
                {id:51,conds:[{condType:'DUNGEON_COND_FINISH_CHALLENGE',param:[1,0,0]}]}
                """, DungeonPassConfigData.class));
        var dungeon = new DungeonManager(scene, data);
        scene.setDungeonManager(dungeon);
        try {
            for (int id : monsters) {
                if (!oldMonsters.containsKey(id)) {
                    oldMonsters.put(id, monsterData.put(id, JsonUtils.decode(
                            "{id:%d,hpBase:100,affix:[],propGrowCurves:[]}".formatted(id), MonsterData.class)));
                }
            }
            var keyPosition = MaterialDomainFallback.keyPosition(sceneId, new Position(x, y, z + 10));
            var rewardPosition = MaterialDomainFallback.rewardPosition(sceneId);
            assertEquals(treeId, MaterialDomainFallback.rewardStatueId(sceneId));
            assertEquals(x, keyPosition.getX(), 0.05);
            assertEquals(z, keyPosition.getZ(), 0.05);
            assertTrue(rewardPosition.getZ() < z - 35);
            assertTrue(MissingDomainFallbackManager.prepareEncounter(scene, data,
                    combatGroup, rewardGroup, 9001, 7, encounter.spawnConfigIds(), monsters,
                    keyPosition, treeId, rewardPosition));

            var key = assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(9001, combatGroup));
            var tree = assertInstanceOf(EntityGadget.class, scene.getEntityByConfigId(4001, rewardGroup));
            assertTrue(assertInstanceOf(GadgetWorktop.class, key.getContent()).getWorktopOptions().contains(7));
            assertFalse(tree.isInteractEnabled());
            assertTrue(MissingDomainFallbackManager.handleSelectWorktopOption(scene, key, 7));
            assertEquals(count, scene.getChallenge().getGoal());
            var first = assertInstanceOf(EntityMonster.class, scene.getEntityByConfigId(1001, combatGroup));
            assertEquals(firstMonster, first.getMonsterData().getId());
            for (int configId = 1001; configId < 1001 + count; configId++) {
                var monster = assertInstanceOf(EntityMonster.class, scene.getEntityByConfigId(configId, combatGroup));
                assertEquals(monsters[configId - 1001], monster.getMonsterData().getId());
                scene.removeEntity(monster, VisionType.VisionType_VISION_REMOVE);
                scene.getChallenge().onMonsterDeath(monster);
                scheduler.runTasks();
                scheduler.runTasks();
                if (encounter.replaceEachKill() && configId == 1001) {
                    assertNotNull(scene.getEntityByConfigId(1004, combatGroup));
                    assertNull(scene.getEntityByConfigId(1005, combatGroup));
                }
            }
            assertTrue(scene.getChallenge().isSuccess());
            assertTrue(dungeon.isFinishedSuccessfully());
            assertTrue(tree.isInteractEnabled());
            assertEquals(401, tree.getState());
            assertInstanceOf(GadgetRewardStatue.class, tree.getContent());
        } finally {
            oldMonsters.forEach((id, previous) -> {
                if (previous == null) monsterData.remove((int) id);
                else monsterData.put((int) id, previous);
            });
            if (oldKey == null) gadgetData.remove(70360010);
            else gadgetData.put(70360010, oldKey);
            if (oldTree == null) gadgetData.remove(treeId);
            else gadgetData.put(treeId, oldTree);
            if (oldRule == null) rules.remove(51);
            else rules.put(51, oldRule);
            GameData.setConfigGlobalCombat(oldCombat);
        }
    }

    @Test
    void rewardMenuAndItsAlternatePaymentsUseTheExistingClaimProtocol() {
        var selection = GadgetInteractReq.newBuilder()
                .setOpType(InterOpType.InterOpType_INTER_OP_START)
                .setResinCostTypeValue(1);
        assertTrue(DomainStatueClaimHelper.shouldOpenUiOnly(selection.build()));
        selection.setOpTypeValue(0);
        assertFalse(DomainStatueClaimHelper.shouldOpenUiOnly(selection.setResinCostTypeValue(6).build()));
        assertEquals(DomainStatueClaimHelper.ClaimMode.FRAGILE,
                DomainStatueClaimHelper.resolve(selection.build()));
        assertEquals(DomainStatueClaimHelper.ClaimMode.HCOIN,
                DomainStatueClaimHelper.resolve(selection.setResinCostTypeValue(8).build()));
    }

    private static void setServerField(GameServer server, String name, Object value) throws Exception {
        var field = GameServer.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(server, value);
    }

    private static void assertArena(int scene, int clientScene, boolean talent) {
        assertTrue(DomainDungeonHelper.usesRemappedDomainArena(data(scene, talent)));
        assertEquals(clientScene, DomainDungeonHelper.resolveClientSceneId(scene));
        assertNotNull(MaterialDomainFallback.encounterFor(data(scene, talent)));
    }

    private static DungeonData data(int sceneId, boolean talent) {
        return JsonUtils.decode("{sceneId:%d,showLevel:88,subType:'DUNGEON_SUB_%s'}"
                .formatted(sceneId, talent ? "TALENT" : "WEAPON"), DungeonData.class);
    }
}
