package emu.grasscutter.scripts;

import static emu.grasscutter.scripts.constants.EventType.EVENT_TIMER_EVENT;
import static emu.grasscutter.scripts.constants.EventType.EVENT_TIME_AXIS_PASS;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityRegion;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.SceneGroupInstance;
import emu.grasscutter.game.world.WorldBossSpawnHelper;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.game.world.TestWorld.TestPlayer;
import emu.grasscutter.game.world.TestWorld.TestScene;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.constants.ScriptRegionShape;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.TwoArgFunction;
import javax.script.SimpleBindings;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

@ExtendWith(ServerResourceFixture.class)
final class SceneScriptLifecycleTest {
    private static boolean bigWorldScripts;
    private TestPlayer player;
    private TestWorld world;
    private TestScene scene;

    @BeforeAll
    static void loadScriptEngine() throws Exception {
        ScriptLoader.init();
        // Scene 3 then skips loading Lua resources the test checkout does not have.
        bigWorldScripts = Grasscutter.getConfig().server.game.enableScriptInBigWorld;
        Grasscutter.getConfig().server.game.enableScriptInBigWorld = false;
    }

    @AfterAll
    static void restoreConfig() {
        Grasscutter.getConfig().server.game.enableScriptInBigWorld = bigWorldScripts;
    }

    @BeforeEach
    void createScene() {
        player = new TestPlayer();
        world = TestWorld.create(player);
        scene = new TestScene(world, 3, SceneType.SCENE_WORLD);
    }

    @Test
    void oceanidLuaReceivesThePlayerUidAndCanStillCallScriptLib() {
        var context = SceneScriptManager.contextWithUid(12345);
        assertEquals(12345, context.get("uid").toint());
        var closed = ScriptLoader.getScriptLibLua()
                .get("GetActivityOpenAndCloseTimeByScheduleId").call(context, LuaValue.valueOf(-1));
        assertEquals(0, closed.get(1).toint());
    }

    @Test
    void oceanidEngagesOnArenaEntryAndStartsOnce() throws Exception {
        assertOceanidStartsWhenArenaAndWorktopAreReady(true);
    }

    @Test
    void oceanidEngagesWhenTheWorktopAppearsAfterThePlayerEnters() throws Exception {
        assertOceanidStartsWhenArenaAndWorktopAreReady(false);
    }

    private void assertOceanidStartsWhenArenaAndWorktopAreReady(boolean worktopReady) throws Exception {
        var manager = scene.getScriptManager();
        int groupId = WorldBossSpawnHelper.OCEANID_GROUP;
        var group = SceneGroup.of(groupId);
        group.setBindings(new SimpleBindings());
        var avatar = new RosterAvatar(scene, false);
        var entrant = new RosterPlayer(7013);
        entrant.getTeamManager().getActiveTeam().add(avatar);
        entrant.getPosition().setX(1788.556f).setY(199.9f).setZ(277.001f);
        scene.getPlayers().add(entrant);
        scene.getEntities().put(avatar.getId(), avatar);

        var arena = new SceneRegion();
        arena.group = group;
        arena.config_id = 769059;
        arena.shape = ScriptRegionShape.SPHERE;
        arena.pos = entrant.getPosition().clone();
        arena.radius = 45;
        manager.registerRegion(new EntityRegion(scene, arena));
        manager.getCachedGroupInstances().put(groupId, new SceneGroupInstance(group, player));
        manager.getVariables(groupId).put("boss_exist", 1);

        var gadgetData = emu.grasscutter.data.GameData.getGadgetDataMap();
        var saved = gadgetData.put(70360001, emu.grasscutter.utils.JsonUtils.decode(
                "{\"id\":70360001,\"type\":\"Worktop\"}", emu.grasscutter.data.excels.GadgetData.class));
        EntityGadget starter;
        try {
            starter = new EntityGadget(scene, 70360001, arena.pos);
        } finally {
            if (saved == null) gadgetData.remove(70360001);
            else gadgetData.put(70360001, saved);
        }
        starter.setGroupId(groupId);
        starter.setConfigId(769062);
        if (worktopReady) scene.getEntities().put(starter.getId(), starter);
        var called = new ArrayList<Integer>();
        group.getBindings().put("start_oceanid", new TwoArgFunction() {
            @Override
            public LuaValue call(LuaValue context, LuaValue data) {
                var selection = (ScriptArgs) data.touserdata();
                assertEquals(769062, selection.param1);
                assertEquals(2901, selection.param2);
                called.add(context.get("uid").toint());
                scene.getEntities().remove(starter.getId());
                return LuaValue.ZERO;
            }
        });
        var option = new SceneTrigger();
        option.currentGroup = group;
        option.setName("SELECT_OPTION_769067");
        option.setAction("start_oceanid");
        option.setSource("");
        option.setTrigger_count(0);
        option.setEvent(EventType.EVENT_SELECT_OPTION);
        manager.registerTrigger(option);

        var enter = new ScriptArgs(groupId, EventType.EVENT_ENTER_REGION, arena.config_id)
                .setTargetEntityId(avatar.getId());
        var barrier = new ScriptArgs(groupId, EventType.EVENT_TIMER_EVENT);
        entrant.getPosition().addX(100f);
        manager.callEvent(enter).get();
        manager.callEvent(barrier).get();
        assertTrue(called.isEmpty());
        entrant.getPosition().set(arena.pos);

        manager.callEvent(enter).get();
        manager.callEvent(barrier).get();
        if (!worktopReady) {
            assertTrue(called.isEmpty());
            scene.getEntities().put(starter.getId(), starter);
            manager.callEvent(new ScriptArgs(groupId, EventType.EVENT_GADGET_CREATE, starter.getConfigId())).get();
            manager.callEvent(barrier).get();
        }
        manager.callEvent(enter).get();
        manager.callEvent(barrier).get();
        assertEquals(List.of(7013), called);
    }

    @Test
    void oceanidStageInitializationKeepsTheNativeWaveTriggerAlive() throws Exception {
        var manager = scene.getScriptManager();
        int groupId = WorldBossSpawnHelper.OCEANID_GROUP;
        var group = SceneGroup.of(groupId);
        group.setBindings(new SimpleBindings());
        manager.getCachedGroupInstances().put(groupId, new SceneGroupInstance(group, player));
        manager.getVariables(groupId).put("stage", 0);

        var seen = new ArrayList<Integer>();
        group.getBindings().put("on_stage", new TwoArgFunction() {
            @Override
            public LuaValue call(LuaValue context, LuaValue data) {
                var event = (ScriptArgs) data.touserdata();
                if (event.param1 == event.param2) return LuaValue.valueOf(-1);
                seen.add(event.param1);
                return LuaValue.ZERO;
            }
        });
        var trigger = new SceneTrigger();
        trigger.currentGroup = group;
        trigger.setName("VARIABLE_CHANGE_769029");
        trigger.setAction("on_stage");
        trigger.setSource("stage");
        trigger.setTrigger_count(0);
        trigger.setEvent(EventType.EVENT_VARIABLE_CHANGE);
        manager.registerTrigger(trigger);

        var lib = ScriptLoader.getScriptLib();
        lib.setSceneScriptManager(manager);
        lib.setCurrentGroup(group);
        try {
            lib.SetGroupVariableValue("stage", 0);
            for (int stage = 1; stage <= 6; stage++) {
                lib.SetGroupVariableValue("stage", stage);
                lib.SetGroupVariableValueByGroup("stage", stage, groupId);
            }
        } finally {
            lib.removeCurrentGroup();
            lib.removeSceneScriptManager();
        }
        manager.callEvent(new ScriptArgs(groupId, EventType.EVENT_TIMER_EVENT)).get();
        assertEquals(List.of(1, 2, 3, 4, 5, 6), seen);
    }

    @Test
    void oceanidTempWaveDispatchesItsNativeLuaVariableEventOnce() throws Exception {
        var manager = scene.getScriptManager();
        var group = SceneGroup.of(WorldBossSpawnHelper.OCEANID_GROUP);
        group.setBindings(new SimpleBindings());
        var received = new ArrayList<Integer>();
        group.getBindings().put("advance_wave", new TwoArgFunction() {
            @Override
            public LuaValue call(LuaValue context, LuaValue data) {
                var event = (ScriptArgs) data.touserdata();
                assertEquals("monster_wave", data.get("source_name").tojstring());
                assertEquals(received.isEmpty() ? 0 : received.getLast(), event.param2);
                received.add(event.param1);
                return LuaValue.ZERO;
            }
        });
        var trigger = new SceneTrigger();
        trigger.currentGroup = group;
        trigger.setName("VARIABLE_CHANGE_769069");
        trigger.setAction("advance_wave");
        trigger.setSource("monster_wave");
        trigger.setTrigger_count(0);
        trigger.setEvent(EventType.EVENT_VARIABLE_CHANGE);
        manager.registerTrigger(trigger);

        for (int wave : new int[] {2, 2, 3, 4, 5}) manager.setGroupTempValue(group.id, "monster_wave", wave);
        manager.callEvent(new ScriptArgs(group.id, EventType.EVENT_TIMER_EVENT)).get();
        assertEquals(List.of(2, 3, 4, 5), received);
    }

    @Test
    void oceanidNativeDeathTimerCannotRecreateAClaimedFlower() {
        var group = SceneGroup.of(WorldBossSpawnHelper.OCEANID_GROUP);
        var flower = new SceneGadget();
        flower.config_id = 769054;
        flower.gadget_id = 70210106;
        group.gadgets = Map.of(flower.config_id, flower);
        var args = new LuaTable();
        args.set("config_id", flower.config_id);
        var lib = ScriptLoader.getScriptLib();
        lib.setCurrentGroup(group);
        lib.setSceneScriptManager(scene.getScriptManager());
        emu.grasscutter.game.world.WorldBossClaimHelper.suppressFlower(group.id, 10_000);
        try {
            assertEquals(0, lib.CreateGadget(args));
            assertNull(scene.getEntityByConfigId(flower.config_id, group.id));
        } finally {
            emu.grasscutter.game.world.WorldBossClaimHelper.clearFlowerSuppress(group.id);
            lib.removeCurrentGroup();
            lib.removeSceneScriptManager();
        }
    }

    @Test
    void missingReplacementActivityHasClosedScheduleBounds() {
        var schedule = new ScriptLib().GetActivityOpenAndCloseTimeByScheduleId(-1);

        assertEquals(0, schedule.get(1).tolong());
        assertEquals(0, schedule.get(2).tolong());
    }

    @Test
    void groupZeroUpdatesTheCurrentArenasPlatformAndWorktop() {
        var lib = new ScriptLib();
        var group = group();
        var data = emu.grasscutter.data.GameData.getGadgetDataMap();
        int template = 99900001;
        data.put(template, emu.grasscutter.utils.JsonUtils.decode(
                "{\"id\":99900001,\"type\":\"Worktop\"}", emu.grasscutter.data.excels.GadgetData.class));
        try {
            var starter = new emu.grasscutter.game.entity.EntityGadget(
                    scene, template, new emu.grasscutter.game.world.Position());
            starter.setGroupId(group.id);
            starter.setConfigId(769062);
            starter.buildContent();
            scene.getEntities().put(starter.getId(), starter);
            lib.setSceneScriptManager(scene.getScriptManager());
            lib.setCurrentGroup(group);

            assertEquals(0, lib.SetGroupGadgetStateByConfigId(0, starter.getConfigId(), 201));
            assertEquals(201, starter.getState());
            assertEquals(0, lib.SetWorktopOptionsByGroupId(0, starter.getConfigId(), new int[]{2901}));
        } finally {
            lib.removeCurrentGroup();
            lib.removeSceneScriptManager();
            data.remove(template);
        }
    }

    @Test
    void destroySavesGroupProgressBeforeClearingIt() {
        var manager = scene.getScriptManager();
        manager.getCachedGroupInstances().put(7, new SceneGroupInstance(group(), player));

        manager.onDestroy();

        assertEquals(1, scene.saves);
        assertEquals(1, scene.cachedGroupsAtSave);
        assertTrue(manager.getCachedGroupInstances().isEmpty());
    }

    @Test
    void destroyDuringAnEventSavesWhenTheEventReturns() throws Exception {
        var savesDuringEvent = new AtomicInteger(-1);
        var manager =
                new SceneScriptManager(scene) {
                    @Override
                    public Set<SceneTrigger> getTriggersByEvent(int eventId) {
                        onDestroy(); // e.g. the event's Lua moved the last player out
                        savesDuringEvent.set(scene.saves);
                        return new HashSet<>();
                    }
                };

        manager.callEvent(new ScriptArgs(7, EventType.EVENT_GADGET_CREATE)).get();

        assertEquals(0, savesDuringEvent.get());
        assertEquals(1, scene.saves);
    }

    @Test
    void offeringEventsWaitForTheirOwnGroupWithoutBlockingOtherGroups() throws Exception {
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var visits = new AtomicInteger();
        var manager =
                new SceneScriptManager(scene) {
                    @Override
                    public Set<SceneTrigger> getTriggersByEvent(int eventId) {
                        if (visits.incrementAndGet() == 1) {
                            entered.countDown();
                            try {
                                assertTrue(release.await(5, java.util.concurrent.TimeUnit.SECONDS));
                            } catch (InterruptedException exception) {
                                Thread.currentThread().interrupt();
                                throw new AssertionError(exception);
                            }
                        }
                        return Set.of();
                    }
                };
        var first = manager.callEvent(new ScriptArgs(7, EventType.EVENT_OFFERING_LEVELUP, 1, 2));
        try {
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
            var second =
                    manager.callEvent(new ScriptArgs(7, EventType.EVENT_OFFERING_LEVELUP, 1, 3));
            manager.callEvent(new ScriptArgs(8, EventType.EVENT_OFFERING_LEVELUP, 5, 1))
                    .get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(2, visits.get());
            assertFalse(second.isDone());
            release.countDown();
            first.get(5, java.util.concurrent.TimeUnit.SECONDS);
            second.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(3, visits.get());
        } finally {
            release.countDown();
        }
    }

    @Test
    void luaOfferingQueryReadsTheWorldHostAndHandlesMissingContext() throws Exception {
        var savePath = java.nio.file.Path.of("data/offering_levels.json");
        byte[] previousSave =
                java.nio.file.Files.exists(savePath)
                        ? java.nio.file.Files.readAllBytes(savePath)
                        : null;
        player.setUid(991794);
        player.getQuestGlobalVariables().put(910005, 7);
        var lib = new ScriptLib();
        assertEquals(0, lib.GetOfferingLevel(5));
        lib.setSceneScriptManager(scene.getScriptManager());
        try {
            assertEquals(7, lib.GetOfferingLevel(5));
            assertEquals(0, lib.GetOfferingLevel(-1));
        } finally {
            lib.removeSceneScriptManager();
            var field =
                    emu.grasscutter.game.entity.gadget.OfferingHelper.class.getDeclaredField(
                            "LEVELS");
            field.setAccessible(true);
            ((Map<?, ?>) field.get(null)).remove(player.getUid());
            if (previousSave == null) java.nio.file.Files.deleteIfExists(savePath);
            else java.nio.file.Files.write(savePath, previousSave);
        }
    }

    @Test
    void groupTimerFiresOnceAfterItsSeconds() {
        var events = new ArrayList<ScriptArgs>();
        var manager = timerManager(events);

        assertEquals(0, manager.createGroupTimerEvent(7, "wave", 1.0));
        int ticks = (int) Math.ceil(1000d / Configuration.GAME_INFO.tickRateMs);
        tick(ticks - 1);
        assertTrue(events.isEmpty(), "fired before one second of ticks");
        tick(1);
        assertEquals(1, events.size());
        assertEquals("wave", events.get(0).getEventSource());
        assertEquals(7, events.get(0).getGroupId());
        tick(3 * ticks);
        assertEquals(1, events.size(), "a group timer is one-shot");
    }

    @Test
    void cancelledGroupTimerNeverFires() {
        var events = new ArrayList<ScriptArgs>();
        var manager = timerManager(events);

        manager.createGroupTimerEvent(7, "wave", 1.0);
        manager.cancelGroupTimerEvent(7, "wave");
        tick(30);

        assertTrue(events.isEmpty());
    }

    @Test
    void luaSceneUidListHasNumericArrayKeys() {
        player.setUid(7001);
        var guest = new TestPlayer();
        guest.setUid(7002);
        scene.getPlayers().addAll(List.of(player, guest));
        var lib = new ScriptLib();
        lib.setSceneScriptManager(scene.getScriptManager());
        try {
            var list = lib.GetSceneUidList();
            assertEquals(2, list.length());
            assertEquals(7001, list.get(1).toint());
            assertEquals(7002, list.get(2).toint());
        } finally {
            lib.removeSceneScriptManager();
        }
    }

    @Test
    void luaDefeatQueryUsesTheRequestedPlayersWholeTeam() {
        var host = new RosterPlayer(7011);
        var guest = new RosterPlayer(7012);
        scene.getPlayers().addAll(List.of(host, guest));
        var downed = new RosterAvatar(scene, true);
        var reserve = new RosterAvatar(scene, false);
        var guestActive = new RosterAvatar(scene, false);
        host.getTeamManager().getActiveTeam().addAll(List.of(downed, reserve));
        guest.getTeamManager().getActiveTeam().add(guestActive);
        scene.getEntities().put(downed.getId(), downed);
        scene.getEntities().put(guestActive.getId(), guestActive);
        var lib = new ScriptLib();
        lib.setSceneScriptManager(scene.getScriptManager());
        try {
            assertFalse(lib.IsPlayerAllAvatarDie(host.getUid()), "unspawned living reserve still counts");
            host.getTeamManager().getActiveTeam().remove(reserve);
            assertTrue(lib.IsPlayerAllAvatarDie(host.getUid()), "another player's health is irrelevant");
            assertFalse(lib.IsPlayerAllAvatarDie(guest.getUid()));
        } finally {
            lib.removeSceneScriptManager();
        }
    }

    @Test
    void luaTimeAxisDeliversAllAuthoredMarkersInSecondsAndOneBasedOrder() {
        var events = new ArrayList<ScriptArgs>();
        var manager = timerManager(events);
        var lib = new ScriptLib();
        lib.setSceneScriptManager(manager);
        lib.setCurrentGroup(group());
        try {
            assertEquals(0, lib.InitTimeAxis("levelCountDown", new int[] {1, 3}, false));
            tick(axisTicks(1) - 1);
            assertTrue(events.isEmpty());
            tick(1);
            assertEquals(List.of(1), events.stream().map(ScriptArgs::getParam1).toList());
            tick(axisTicks(3) - axisTicks(1));
            assertEquals(List.of(1, 2), events.stream().map(ScriptArgs::getParam1).toList());
            assertTrue(events.stream().allMatch(event -> event.type == EVENT_TIME_AXIS_PASS
                    && "levelCountDown".equals(event.getEventSource())));
            tick(axisTicks(3));
            assertEquals(2, events.size());
        } finally {
            lib.removeCurrentGroup();
            lib.removeSceneScriptManager();
            manager.onDestroy();
        }
    }

    @Test
    void luaTimeAxisReplacementAndCancellationStayInTheirOwnGroup() {
        var events = new ArrayList<ScriptArgs>();
        var manager = timerManager(events);
        var lib = new ScriptLib();
        var first = group();
        var second = group();
        second.id = 8;
        lib.setSceneScriptManager(manager);
        try {
            lib.setCurrentGroup(first);
            assertEquals(0, lib.InitTimeAxis("sandworm_alert_axis", new int[] {1}, true));
            lib.setCurrentGroup(second);
            assertEquals(0, lib.InitTimeAxis("sandworm_alert_axis", new int[] {1}, true));
            tick(axisTicks(1));
            assertEquals(List.of(7, 8), events.stream().map(ScriptArgs::getGroupId).sorted().toList());
            events.clear();

            lib.setCurrentGroup(first);
            assertEquals(0, lib.EndTimeAxis("sandworm_alert_axis"));
            lib.setCurrentGroup(second);
            assertEquals(0, lib.InitTimeAxis("sandworm_alert_axis", new int[] {2}, false));
            tick(axisTicks(1));
            assertTrue(events.isEmpty(), "both old repeating axes must be cancelled");
            tick(axisTicks(2) - axisTicks(1));
            assertEquals(List.of(8), events.stream().map(ScriptArgs::getGroupId).toList());
        } finally {
            lib.removeCurrentGroup();
            lib.removeSceneScriptManager();
            manager.onDestroy();
        }
    }

    @Test
    void luaTemporaryValuesStayInTheirGroupAndScene() {
        var manager = scene.getScriptManager();
        var lib = new ScriptLib();
        var sameGroup = new LuaTable();
        var otherGroup = new LuaTable();
        otherGroup.set(1, LuaValue.valueOf(8));
        var first = group();
        var second = group();
        second.id = 8;
        manager.getCachedGroupInstances().put(second.id, new SceneGroupInstance(second, player));
        lib.setSceneScriptManager(manager);
        lib.setCurrentGroup(first);
        try {
            assertEquals(0, lib.GetGroupTempValue("ELF_CUR_POINT", sameGroup));
            assertEquals(0, lib.SetGroupTempValue("ELF_CUR_POINT", 4, sameGroup));
            assertEquals(0, lib.SetGroupTempValue("ELF_CUR_POINT", 7, otherGroup));
            assertEquals(4, lib.GetGroupTempValue("ELF_CUR_POINT", sameGroup));
            lib.setCurrentGroup(second);
            assertEquals(7, lib.GetGroupTempValue("ELF_CUR_POINT", sameGroup));
            assertFalse(manager.getVariables(8).containsKey("ELF_CUR_POINT"));

            manager.onDestroy();
            assertEquals(0, lib.GetGroupTempValue("ELF_CUR_POINT", sameGroup));
        } finally {
            lib.removeCurrentGroup();
            lib.removeSceneScriptManager();
        }
    }

    private static int axisTicks(int seconds) {
        return (int) Math.ceil(1000d * seconds / Math.max(1, Configuration.GAME_INFO.tickRateMs));
    }

    private static final class RosterPlayer extends TestPlayer {
        private final TeamManager team = new TeamManager(this);

        RosterPlayer(int uid) {
            setUid(uid);
        }

        @Override
        public TeamManager getTeamManager() {
            return team;
        }
    }

    private static final class RosterAvatar extends EntityAvatar {
        RosterAvatar(TestScene scene, boolean dead) {
            super(scene, new Avatar());
            setDead(dead);
        }
    }

    @Test
    void luaTeleportGoesThroughTheWorldAndKeepsTheScene() {
        world.transferResult = false;
        scene.getPlayers().add(player);
        var lib = ScriptLoader.getScriptLib();
        lib.setSceneScriptManager(scene.getScriptManager());
        try {
            var pos = new LuaTable();
            pos.set("x", 1);
            pos.set("y", 2);
            pos.set("z", 3);
            var args = new LuaTable();
            args.set(
                    "uid_list",
                    LuaValue.listOf(new LuaValue[] {LuaValue.valueOf(player.getUid())}));
            args.set("pos", pos);

            assertNotEquals(
                    0, lib.TransPlayerToPos(args), "a rejected transfer must report failure");
            world.transferResult = true;
            assertEquals(0, lib.TransPlayerToPos(args));
        } finally {
            lib.removeSceneScriptManager();
        }

        var transfer = world.transfers.get(0);
        assertEquals(3, transfer.getSceneId());
        assertEquals(TeleportType.SCRIPT, transfer.getTeleportType());
        assertEquals(2f, transfer.getTeleportTo().getY());
        assertTrue(scene.getPlayers().contains(player));
        assertFalse(scene.getScriptManager().isDestroyed());
    }

    private SceneScriptManager timerManager(List<ScriptArgs> events) {
        var group = group();
        var trigger = new SceneTrigger();
        trigger.setName("TIMER_EVENT_wave");
        trigger.setEvent(EVENT_TIMER_EVENT);
        trigger.setSource("wave");
        trigger.currentGroup = group;
        group.triggers = Map.of(trigger.getName(), trigger);
        return new SceneScriptManager(scene) {
            @Override
            public SceneGroup getGroupById(int groupId) {
                return groupId == group.id ? group : null;
            }

            @Override
            public Future<?> callEvent(ScriptArgs params) {
                events.add(params);
                return CompletableFuture.completedFuture(null);
            }
        };
    }

    private void tick(int count) {
        for (int i = 0; i < count; i++) scene.getScheduler().runTasks();
    }

    private static SceneGroup group() {
        var group = new SceneGroup();
        group.id = 7;
        return group;
    }
}
