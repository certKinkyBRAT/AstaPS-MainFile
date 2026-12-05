package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.ByteString;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.data.excels.EnvAnimalGatherConfigData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.ability.actions.ActionKillSelf;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.dungeons.DungeonSystem;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.TestWorld.TestPlayer;
import emu.grasscutter.game.world.TestWorld.TestScene;
import emu.grasscutter.game.world.data.TeleportProperties;
import emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class WorldQuestFixesTest {
    private static final int DUNGEON = 990_001;
    private static final int DUNGEON_SCENE = 990_002;
    private static final int GADGET = 990_003;
    private static final int ANIMAL = 990_004;
    private static boolean bigWorldScripts;
    private TestPlayer player;
    private TestWorld world;
    private TestScene scene;

    @BeforeAll
    static void addResources() throws Exception {
        ScriptLoader.init();
        bigWorldScripts = Grasscutter.getConfig().server.game.enableScriptInBigWorld;
        Grasscutter.getConfig().server.game.enableScriptInBigWorld = false;
        GameData.getDungeonDataMap()
                .put(DUNGEON, decode(DungeonData.class, "{id:%d,sceneId:%d,limitLevel:30}", DUNGEON, DUNGEON_SCENE));
        GameData.getGadgetDataMap().put(GADGET, decode(GadgetData.class, "{id:%d,jsonName:'Test'}", GADGET));
        GameData.getEnvAnimalGatherConfigDataMap()
                .put(ANIMAL, decode(EnvAnimalGatherConfigData.class, "{animalId:%d,gatherItemList:[{id:1,count:1}]}", ANIMAL));
    }

    @AfterAll
    static void removeResources() {
        Grasscutter.getConfig().server.game.enableScriptInBigWorld = bigWorldScripts;
        GameData.getDungeonDataMap().remove(DUNGEON);
        GameData.getGadgetDataMap().remove(GADGET);
        GameData.getEnvAnimalGatherConfigDataMap().remove(ANIMAL);
    }

    @BeforeEach
    void createWorld() {
        player = new TestPlayer();
        world = TestWorld.create(player);
        scene = new TestScene(world, 3, SceneType.SCENE_WORLD);
        player.setScene(scene);
    }

    @Test
    void stampingDeviceWaitsForContactAndDamagesTheBossBeforeDespawning() {
        var removed = new ArrayList<Integer>();
        var bossHpAtRemoval = new ArrayList<Float>();
        scene = new TestScene(world, 3, SceneType.SCENE_WORLD) {
            @Override
            public void removeEntity(emu.grasscutter.game.entity.GameEntity entity, VisionType type) {
                assertEquals(VisionType.VisionType_VISION_REMOVE, type);
                if (getEntities().containsKey(entity.getId())) {
                    removed.add(entity.getId());
                    bossHpAtRemoval.add(getEntities().values().stream()
                            .filter(WorldBossSpawnHelper::isKnuckleArenaBoss).findFirst().orElseThrow()
                            .getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
                }
                super.removeEntity(entity, type);
            }
        };
        var boss = new EntityMonster(scene, decode(MonsterData.class,
                "{id:24100103,type:'MONSTER_BOSS',hpBase:1000,affix:[]}"), new Position(), new Position(), 1);
        boss.setGroupId(133607102);
        boss.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 1000f);
        boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1000f);
        var device = new EntityMonster(scene, decode(MonsterData.class,
                "{id:24100201,type:'MONSTER_ORDINARY',hpBase:100,affix:[]}"), new Position(), new Position(), 1);
        device.setOwnerEntityId(boss.getId());
        device.getPosition().setX(10f);
        scene.getEntities().put(boss.getId(), boss);
        scene.getEntities().put(device.getId(), device);
        var gadgetData = GameData.getGadgetDataMap();
        int bulletId = 42410012;
        var previous = gadgetData.put(bulletId, decode(GadgetData.class, "{id:%d}", bulletId));
        try {
            var projectile = new EntityGadget(scene, bulletId, new Position(10f, 0f, 0f));
            projectile.setOwner(device);
            var unrelated = new EntityGadget(scene, bulletId, new Position());
            scene.getEntities().put(projectile.getId(), projectile);
            scene.getEntities().put(unrelated.getId(), unrelated);
            KnuckleDuckleCombat.reserveDeviceSpawn(boss, null, new AbilityModifierAction(), new Position());
            var killSelf = new ActionKillSelf();
            var action = new AbilityModifierAction();
            action.configIdArray = new int[] {24100202};
            assertTrue(killSelf.execute(null, action, ByteString.EMPTY, device));
            assertTrue(scene.getEntities().containsKey(device.getId()));
            action.configIdArray = new int[] {24100201, 24100202};
            assertTrue(killSelf.execute(null, action, ByteString.EMPTY, device));
            int ticks = 4 + 1500 / Math.max(1, emu.grasscutter.config.Configuration.GAME_INFO.tickRateMs);
            for (int i = 0; i < ticks; i++) scene.getScheduler().runTasks();
            assertTrue(scene.getEntities().containsKey(device.getId()));
            assertEquals(1000f, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertTrue(removed.isEmpty());

            projectile.getPosition().set(boss.getPosition());
            scene.handleAttack(AttackResult.newBuilder().setAttackerId(projectile.getId())
                    .setDefenseId(boss.getId()).setDamage(50f).build());
            assertTrue(killSelf.execute(null, action, ByteString.EMPTY, device));
            assertEquals(List.of(device.getId(), projectile.getId()), removed);
            assertEquals(List.of(950f, 950f), bossHpAtRemoval);
            assertEquals(950f, boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
            assertSame(unrelated, scene.getEntities().get(unrelated.getId()));
        } finally {
            if (previous == null) gadgetData.remove(bulletId);
            else gadgetData.put(bulletId, previous);
        }
    }

    @Test
    void thunderManifestationCanSpawnWithoutQuestProgress() {
        var template = decode(MonsterData.class, "{id:20070101,type:'MONSTER_BOSS',hpBase:100,affix:[]}");
        var previous = GameData.getMonsterDataMap().put(20070101, template);
        try {
            scene = new TestScene(world, 3, SceneType.SCENE_WORLD) {
                @Override
                public void broadcastPacket(emu.grasscutter.net.packet.BasePacket packet) {}
            };
            player.setScene(scene);
            player.getPosition().set(new Position(-4707.957f, 479.992f, -4259.036f));
            scene.getPlayers().add(player);

            WorldBossSpawnHelper.spawnMissingWorldBosses(scene);
            WorldBossSpawnHelper.spawnMissingWorldBosses(scene);

            var bosses = scene.getEntities().values().stream()
                    .filter(entity -> entity.getGroupId() == 133222181).toList();
            assertEquals(1, bosses.size());
            assertEquals(20070101, bosses.getFirst().getEntityTypeId());
        } finally {
            if (previous == null) GameData.getMonsterDataMap().remove(20070101);
            else GameData.getMonsterDataMap().put(20070101, previous);
        }
    }

    @Test
    void claimingTheHerdRestartsBothVishaps() {
        var depths = new TestScene(world, 5, SceneType.SCENE_WORLD);
        int[] ids = {26050701, 26050801};
        var previous = new java.util.HashMap<Integer, MonsterData>();
        try {
            for (int id : ids) {
                previous.put(id, GameData.getMonsterDataMap().put(id,
                        decode(MonsterData.class, "{id:%d,type:'MONSTER_BOSS',hpBase:100,affix:[]}", id)));
            }
            assertTrue(WorldBossSpawnHelper.restartScriptedEncounter(depths, 155005095));
            assertTrue(WorldBossSpawnHelper.restartScriptedEncounter(depths, 155005095));
            var herd = depths.getEntities().values().stream()
                    .filter(entity -> entity.getGroupId() == 155005095)
                    .map(entity -> entity.getEntityTypeId()).sorted().toList();
            assertEquals(List.of(26050701, 26050801), herd);
        } finally {
            previous.forEach((id, data) -> {
                if (data == null) GameData.getMonsterDataMap().remove(id.intValue());
                else GameData.getMonsterDataMap().put(id.intValue(), data);
            });
        }
    }

    @Test
    void portalCleanupTargetsTheChildAndDoesNotKillTheBoss() {
        var boss = animal();
        var effect = new EntityGadget(scene, GADGET, new Position());
        effect.setOwner(boss);
        scene.getEntities().put(boss.getId(), boss);
        scene.getEntities().put(effect.getId(), effect);

        var action = new emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction();
        action.otherTargets = java.util.Map.of("$type", "SelectTargetsByChildren", "configID", GADGET);
        var handler = new emu.grasscutter.game.ability.actions.ActionKillSelf();
        assertTrue(handler.execute(null, action, com.google.protobuf.ByteString.EMPTY, boss));
        assertEquals(1, scene.kills);
        scene.getEntities().remove(effect.getId());
        assertTrue(handler.execute(null, action, com.google.protobuf.ByteString.EMPTY, boss));
        assertEquals(1, scene.kills, "An absent child must never make its caster the target");
    }

    @Test
    void rejectedTransferKeepsThePendingTeleport() {
        var pending = new CompletableFuture<Void>();
        player.setQueuedTeleport(pending);

        var unknownScene =
                TeleportProperties.builder().sceneId(990_999).teleportType(TeleportType.WAYPOINT).build();
        assertFalse(world.transferPlayerToScene(player, unknownScene));

        assertSame(pending, player.getQueuedTeleport());
        assertFalse(pending.isCancelled());
    }

    @Test
    void lockedTimeIsNotCountedAfterUnlock() throws Exception {
        long before = world.getWorldTime();
        world.lockTime(true);
        Thread.sleep(300);
        world.lockTime(false);

        assertTrue(world.getWorldTime() - before < 200, "locked time leaked into world time");
    }

    @Test
    void unloadingAGroupWithoutABlockDoesNotThrow() {
        assertDoesNotThrow(() -> scene.unloadGroup(null, 7));
    }

    @Test
    void rejectedDungeonEntryKeepsTheReconnectOrigin() {
        world.transferResult = false;
        var dungeons = new DungeonSystem(null);

        assertFalse(dungeons.enterDungeon(player, 1, DUNGEON, true));
        assertFalse(dungeons.handoffDungeon(player, DUNGEON, List.of()));
        assertEquals(0, player.getPrevSceneForDungeon());
    }

    @Test
    void openWorldEntryChecksLevelAndSameSceneReentry() {
        player.level = 20;
        assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 5, DUNGEON));

        player.level = 60;
        var dungeonScene = new TestScene(world, DUNGEON_SCENE, SceneType.SCENE_DUNGEON);
        dungeonScene.setDungeonManager(new DungeonManager(dungeonScene, GameData.getDungeonDataMap().get(DUNGEON)));
        dungeonScene.setPrevScenePoint(5);
        player.setScene(dungeonScene);
        assertTrue(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 5, DUNGEON));
        assertFalse(DomainDungeonHelper.canEnterDungeonFromOpenWorld(player, 6, DUNGEON));
    }

    @Test
    void finishedDungeonSettlesOnce() {
        var dungeonScene = new TestScene(world, DUNGEON_SCENE, SceneType.SCENE_DUNGEON);
        var manager = new DungeonManager(dungeonScene, GameData.getDungeonDataMap().get(DUNGEON));
        int[] settles = {0};
        dungeonScene.addDungeonSettleObserver((dungeon, reason) -> settles[0]++);

        manager.finishDungeon();
        manager.finishDungeon();

        assertEquals(1, settles[0]);
    }

    @Test
    void gadgetInteractionIsCreditedOnlyWhenEnabled() {
        var gadget = new EntityGadget(scene, GADGET, new Position());
        var request = GadgetInteractReq.newBuilder().setGadgetId(GADGET).build();

        gadget.setInteractEnabled(false);
        gadget.onInteract(player, request);
        assertTrue(player.interactedGadgets.isEmpty());

        gadget.setInteractEnabled(true);
        gadget.onInteract(player, request);
        assertEquals(List.of(GADGET), player.interactedGadgets);
    }

    @Test
    void animalGatherRewardsAndCreditsOnce() {
        var animal = animal();
        var request = GadgetInteractReq.newBuilder().setGadgetId(GADGET).build();

        player.addItemResult = false;
        animal.onInteract(player, request);
        assertFalse(animal.isEnvGatherRewarded(), "a full bag must leave the animal gatherable");
        assertTrue(player.interactedGadgets.isEmpty());

        player.addItemResult = true;
        animal.onInteract(player, request);
        animal.onInteract(player, request);
        assertEquals(2, player.itemsAdded);
        assertEquals(List.of(GADGET), player.interactedGadgets);
        assertEquals(1, scene.kills);
    }

    @Test
    void commissionCountsAMonsterDeathOnceForTheHost() {
        var monster = animal();
        monster.setGroupId(5);

        monster.onDeath(0);
        monster.onDeath(0);

        assertEquals(1, player.commissionKills);
    }

    private EntityMonster animal() {
        var data = decode(MonsterData.class, "{id:%d,type:'MONSTER_ENV_ANIMAL'}", ANIMAL);
        return new EntityMonster(scene, data, new Position(), new Position(), 1);
    }

    private static <T> T decode(Class<T> type, String json, Object... args) {
        return JsonUtils.decode(json.formatted(args), type);
    }
}
