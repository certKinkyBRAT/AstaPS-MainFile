package emu.grasscutter.game.tower;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.data.excels.tower.TowerFloorData;
import emu.grasscutter.data.excels.tower.TowerLevelData;
import emu.grasscutter.data.excels.tower.TowerScheduleData;
import emu.grasscutter.game.dungeons.DungeonEndStats;
import emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult.DungeonEndReason;
import emu.grasscutter.game.dungeons.dungeon_results.TowerResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TowerAllDataRspOuterClass.TowerAllDataRsp;
import emu.grasscutter.net.proto.TowerFloorRecordOuterClass.TowerFloorRecord;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.server.packet.send.PacketTowerAllDataRsp;
import emu.grasscutter.utils.JsonUtils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@ExtendWith(ServerResourceFixture.class)
@ResourceLock("GameData")
public final class TowerScheduleAvailabilityTest {
    private static final int SCHEDULE_ID = 45;
    private static final List<Integer> ENTRANCE_FLOORS =
            List.of(1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008);
    private static final List<Integer> SCHEDULE_FLOORS = List.of(2009, 2010, 2011, 2012);
    private final Map<Map<Integer, ?>, Map<Integer, ?>> originalResources = new IdentityHashMap<>();
    private int originalScheduleId;
    private boolean originalRotate;
    private boolean originalCompletionReset;
    private int originalRotationPool;
    private boolean originalSkipEntranceFloors;

    @BeforeEach
    void prepareResources() {
        originalScheduleId = GAME_OPTIONS.tower.scheduleId;
        originalRotate = GAME_OPTIONS.tower.rotate;
        originalCompletionReset = GAME_OPTIONS.tower.resetOnFullClear;
        GAME_OPTIONS.tower.resetOnFullClear = false;
        originalRotationPool = GAME_OPTIONS.tower.rotationPool;
        originalSkipEntranceFloors = GAME_OPTIONS.tower.skipEntranceFloors;
        GAME_OPTIONS.tower.scheduleId = SCHEDULE_ID;
        GAME_OPTIONS.tower.rotate = false;
        GAME_OPTIONS.tower.skipEntranceFloors = true;
        isolate(GameData.getTowerScheduleDataMap());
        isolate(GameData.getTowerFloorDataMap());
        isolate(GameData.getTowerLevelDataMap());
        isolate(GameData.getDungeonDataMap());

        for (int index = 1; index <= 12; index++) {
            int floorId = index <= 8 ? 1000 + index : 2000 + index;
            int groupId = 3000 + index;
            int dungeonId = 4000 + index;
            var floor =
                    JsonUtils.decode(
                            "{\"floorId\":%d,\"floorIndex\":%d,\"levelGroupId\":%d}"
                                    .formatted(floorId, index, groupId),
                            TowerFloorData.class);
            GameData.getTowerFloorDataMap().put(floorId, floor);
            for (int chamber = 1; chamber <= 3; chamber++) {
                int levelId = index * 100 + chamber;
                var level =
                        JsonUtils.decode(
                                "{\"levelId\":%d,\"levelIndex\":%d,\"levelGroupId\":%d,\"dungeonId\":%d}"
                                        .formatted(levelId, chamber, groupId, dungeonId),
                                TowerLevelData.class);
                GameData.getTowerLevelDataMap().put(levelId, level);
            }
            var dungeon =
                    JsonUtils.decode(
                            "{\"id\":%d,\"sceneId\":%d}".formatted(dungeonId, 5000 + index),
                            DungeonData.class);
            GameData.getDungeonDataMap().put(dungeonId, dungeon);
        }
    }

    @AfterEach
    @SuppressWarnings({"rawtypes", "unchecked"})
    void restoreResources() {
        originalResources.forEach(
                (resources, original) -> {
                    resources.clear();
                    ((Map) resources).putAll(original);
                });
        GAME_OPTIONS.tower.scheduleId = originalScheduleId;
        GAME_OPTIONS.tower.rotate = originalRotate;
        GAME_OPTIONS.tower.resetOnFullClear = originalCompletionReset;
        GAME_OPTIONS.tower.rotationPool = originalRotationPool;
        GAME_OPTIONS.tower.skipEntranceFloors = originalSkipEntranceFloors;
    }

    @ParameterizedTest
    @ValueSource(strings = {"schedules", "LHOGNLPBILP"})
    void decodesMoonFloorsAndDropsEmptyScheduleSlots(String scheduleKey) {
        var schedule = schedule(scheduleKey);

        assertEquals(SCHEDULE_ID, schedule.getId());
        assertEquals(ENTRANCE_FLOORS, schedule.getEntranceFloorId());
        assertEquals(1, schedule.getSchedules().size());
        assertEquals(SCHEDULE_FLOORS, schedule.getSchedules().get(0).getFloorList());
    }

    @Test
    void obfuscatedScheduleOpensMoonFloorsInTheAllDataResponse() throws Exception {
        var system = system(schedule("LHOGNLPBILP"));
        var player = player(system);
        var manager = new TowerManager(player);

        var response =
                TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, manager).getData());
        var records = records(response);

        assertTrue(response.getIsFinishedEntranceFloor());
        assertEquals(SCHEDULE_ID, response.getTowerScheduleId());
        assertEquals(4, response.getFloorOpenTimeMapCount());
        assertEquals(
                SCHEDULE_FLOORS.stream().collect(Collectors.toSet()),
                response.getFloorOpenTimeMapMap().keySet());
        for (int floorId : ENTRANCE_FLOORS) {
            var record = records.get(floorId);
            assertNotNull(record);
            assertEquals(3, record.getPassedLevelMapCount());
            assertEquals(
                    9,
                    record.getPassedLevelMapMap().values().stream()
                            .mapToInt(Integer::intValue)
                            .sum());
        }
        var firstMoonFloor = records.get(2009);
        assertNotNull(firstMoonFloor);
        assertEquals(0, firstMoonFloor.getPassedLevelMapCount());
        assertEquals(0, firstMoonFloor.getFloorStarRewardProgress());
        assertEquals(9, response.getSkipToFloorIndex());
        assertEquals(2009, system.getNextFloorId(1008));
        assertEquals(2010, system.getNextFloorId(2009));
        assertEquals(2011, system.getNextFloorId(2010));
        assertEquals(2012, system.getNextFloorId(2011));
        assertEquals(0, system.getNextFloorId(2012));
    }

    @Test
    void existingScheduleRepairsMalformedEntranceRecordsAndSeedsFloorNine() throws Exception {
        var system = system(schedule("LHOGNLPBILP"));
        var player = player(system);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.recordMap = new HashMap<>();
        var oldRecord = new TowerLevelRecord(1008).setLevelStars(0, 6);
        oldRecord.setFloorStarRewardProgress(9);
        data.recordMap.put(1008, oldRecord);
        var missingMap = new TowerLevelRecord(1007);
        missingMap.setPassedLevelMap(null);
        data.recordMap.put(1007, missingMap);
        data.currentFloorId = 2009;
        data.currentLevel = 2;

        var manager = new TowerManager(player);
        var records = manager.getRecordMap();

        assertEquals(9, records.get(1008).getStarCount());
        assertEquals(Map.of(801, 3, 802, 3, 803, 3), records.get(1008).getPassedLevelMap());
        assertEquals(9, records.get(1007).getStarCount());
        assertTrue(records.containsKey(2009));
        assertTrue(records.get(2009).getPassedLevelMap().isEmpty());
        assertTrue(manager.canEnterScheduleFloor());
        assertEquals(2009, data.currentFloorId);
        assertEquals(2, data.currentLevel);
        assertEquals(0, player.saves);
    }

    @Test
    void expiredConfiguredWindowIsActiveOnWireAndKeepsSameScheduleProgress() throws Exception {
        var system = system(schedule("LHOGNLPBILP"));
        var config = system.getTowerScheduleConfig();
        config.setScheduleStartTime(Date.from(Instant.parse("2022-06-01T00:00:00Z")));
        config.setNextScheduleChangeTime(Date.from(Instant.parse("2022-06-16T00:00:00Z")));
        var player = player(system);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.recordMap = new HashMap<>();
        var previousProgress = new TowerLevelRecord(2009).setLevelStars(901, 3);
        previousProgress.setFloorStarRewardProgress(3);
        data.recordMap.put(2009, previousProgress);
        data.currentFloorId = 2009;
        data.currentLevel = 1;
        var manager = new TowerManager(player);

        var response =
                TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, manager).getData());
        long now = Instant.now().getEpochSecond();

        assertTrue(response.getScheduleStartTime() <= now);
        assertTrue(now < response.getNextScheduleChangeTime());
        var brief = new emu.grasscutter.server.packet.send.PacketTowerBriefDataNotify(
                SCHEDULE_ID, system.getScheduleWindow(), true);
        var fields = emu.grasscutter.utils.ProtoWire.parse(brief.getData());
        assertEquals(List.of((long) response.getNextScheduleChangeTime()), fields.get(7));
        assertEquals(List.of((long) response.getScheduleStartTime()), fields.get(4));
        assertEquals(List.of((long) response.getNextScheduleChangeTime()), fields.get(10));
        assertEquals(5, TowerAllDataRsp.NEXT_SCHEDULE_CHANGE_TIME_FIELD_NUMBER);
        assertEquals(4, response.getFloorOpenTimeMapCount());
        for (int openTime : response.getFloorOpenTimeMapMap().values()) {
            assertEquals(response.getScheduleStartTime(), openTime);
        }
        var moonRecord = records(response).get(2009);
        assertNotNull(moonRecord);
        assertEquals(Map.of(901, 3), moonRecord.getPassedLevelMapMap());
        assertEquals(3, moonRecord.getFloorStarRewardProgress());
        assertEquals(SCHEDULE_ID, data.lastScheduleId);
        assertEquals(2009, data.currentFloorId);
        assertEquals(1, data.currentLevel);
        assertEquals(0, player.saves);
    }

    @Test
    void playingEntranceFloorsStillRequiresSixStarsOnFloorEight() throws Exception {
        GAME_OPTIONS.tower.skipEntranceFloors = false;
        var system = system(schedule("schedules"));
        var player = player(system);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.recordMap = new HashMap<>();
        var manager = new TowerManager(player);
        assertFalse(manager.canEnterScheduleFloor());

        var entranceRecord = new TowerLevelRecord(1008).setLevelStars(801, 3).setLevelStars(802, 2);
        data.recordMap.put(1008, entranceRecord);
        assertFalse(manager.canEnterScheduleFloor());

        entranceRecord.setLevelStars(802, 3);
        assertTrue(manager.canEnterScheduleFloor());
    }

    @Test
    void scriptedEntranceFloorsDoNotMakeAnEmptyMoonSchedulePlayable() throws Exception {
        var empty =
                JsonUtils.decode(
                        "{\"scheduleId\":45,\"entranceFloorId\":[1001,1002,1003,1004,1005,1006,1007,1008]}",
                        TowerScheduleData.class);
        empty.onLoad();
        var system = system(empty);
        markFixtureScenesScripted(system);
        var isPlayable = TowerSystem.class.getDeclaredMethod("isPlayable", TowerScheduleData.class);
        isPlayable.setAccessible(true);

        assertEquals(true, isPlayable.invoke(system, schedule("schedules")));
        assertEquals(false, isPlayable.invoke(system, empty));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void repeatedRotationResetsMoonProgressOncePerHour(boolean completionReset) throws Exception {
        GAME_OPTIONS.tower.resetOnFullClear = completionReset;
        var system = system(schedule("schedules"));
        markFixtureScenesScripted(system);
        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;
        GAME_OPTIONS.tower.rotationPool = 1;
        var player = player(system);
        var manager = new TowerManager(player);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.lastRotationPeriod = system.rotationPeriod(new Date()) - 3_600_000L;
        data.recordMap = new HashMap<>();
        data.recordMap.put(2009, new TowerLevelRecord(2009).setLevelStars(901, 3));
        assertEquals(0, manager.getRecordMap().get(2009).getStarCount());
        manager.getRecordMap().get(2009).setLevelStars(901, 3);
        assertEquals(3, manager.getRecordMap().get(2009).getStarCount());
    }

    @Test
    void hourlyPoolExcludesIncompleteRotationsAndAppliesLimitAfterFiltering() throws Exception {
        var system = system(schedule("schedules"));
        var complete = schedule("schedules", 46, SCHEDULE_FLOORS);
        var incomplete = schedule("schedules", 47, List.of(2009, 2010, 2011, 2013));
        GameData.getTowerScheduleDataMap().put(46, complete);
        GameData.getTowerScheduleDataMap().put(47, incomplete);
        markFixtureScenesScripted(system);

        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;
        GAME_OPTIONS.tower.rotationPool = 1;
        var day = Instant.parse("2026-11-30T12:00:00Z");

        assertEquals(List.of(45, 46), system.getPlayableSchedules());
        assertSame(complete, system.getCurrentTowerScheduleData(Date.from(day)));

        GAME_OPTIONS.tower.rotationPool = 0;
        int today = system.getCurrentTowerScheduleData(Date.from(day)).getScheduleId();
        int tomorrow = system.getCurrentTowerScheduleData(Date.from(day.plusSeconds(3_600))).getScheduleId();
        assertEquals(46, today);
        assertEquals(today, tomorrow, "identical chamber scenes are one lineup");
    }

    @Test
    void incompleteChamberGroupNeverOpensViaAConfiguredFallback() throws Exception {
        var system = system(schedule("schedules"));
        markFixtureScenesScripted(system);
        GameData.getTowerLevelDataMap().remove(1203);
        system.getTowerScheduleConfig().setScheduleId(SCHEDULE_ID);
        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;

        assertTrue(system.getPlayableSchedules().isEmpty());
        assertNull(system.getCurrentTowerScheduleData());
        var response = TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, null).getData());
        assertEquals(Retcode.RET_TOWER_NOT_OPEN_VALUE, response.getRetcode());

        GAME_OPTIONS.tower.scheduleId = SCHEDULE_ID;
        assertEquals(SCHEDULE_ID, system.getCurrentTowerScheduleData().getScheduleId());
    }

    @Test
    void sceneValidationRejectsAMissingDeclaredGroupEvenWithAnotherGroupPresent() throws Exception {
        ScriptLoader.init();
        var dir = FileUtils.getScriptPath("Scene");
        Files.createDirectories(dir);
        // Use a unique, non-game scene ID with an isolated script directory.
        int sceneId = java.util.concurrent.ThreadLocalRandom.current().nextInt(990_000_000, 999_000_000);
        var sceneDir = Files.createDirectory(dir.resolve(Integer.toString(sceneId)));
        String prefix = "scene" + sceneId;
        var root = sceneDir.resolve(prefix + ".lua");
        var block = sceneDir.resolve(prefix + "_block1.lua");
        var first = sceneDir.resolve(prefix + "_group101.lua");
        var second = sceneDir.resolve(prefix + "_group102.lua");
        try {
            Files.writeString(root, "blocks = { 1 }");
            Files.writeString(block, "groups = { { id = 101 }, { id = 102 } }");
            Files.writeString(first, "monsters = {}");
            assertFalse(TowerSystem.hasChamberScripts(sceneId));
            Files.writeString(second, "monsters = {}");
            assertTrue(TowerSystem.hasChamberScripts(sceneId));
        } finally {
            Files.deleteIfExists(second);
            Files.deleteIfExists(first);
            Files.deleteIfExists(block);
            Files.deleteIfExists(root);
            Files.delete(sceneDir);
        }
    }

    @SuppressWarnings("unchecked")
    private static void markFixtureScenesScripted(TowerSystem system) throws Exception {
        var scenes = (Map<Integer, Boolean>) field(TowerSystem.class, "scriptedScenes").get(system);
        for (int index = 1; index <= 12; index++) scenes.put(5000 + index, true);
    }

    @Test
    void exitForNowKeepsTheNextChamberAndBothTeamsEvenAfterAZeroStarClear() throws Exception {
        var system = system(schedule("schedules"));
        var player = player(system);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.currentFloorId = 2009;
        var manager = new TowerManager(player);
        manager.rememberAbyssTeams(List.of(List.of(11L), List.of(22L)), 1);

        manager.notifyCurLevelRecordChangeWhenDone(0);
        assertEquals(902, manager.resolveCurrentLevelData().getId());
        manager.leaveChamber();
        manager.clearEntry();

        var restored = new TowerManager(player);
        var response = TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, restored).getData());
        var record = response.getCurLevelRecord();
        assertFalse(record.getIsEmpty());
        assertTrue(record.getIsUpperPart());
        assertEquals(2009, record.getCurFloorId());
        assertEquals(2, record.getCurLevelIndex());
        assertEquals(List.of(11L), record.getTowerTeamList(0).getAvatarGuidListList());
        assertEquals(List.of(22L), record.getTowerTeamList(1).getAvatarGuidListList());
        assertFalse(data.resumeAbyssOnLogin);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void completedRoomAdvancesUnlessThePlayerLeaves(boolean floorCleared, boolean exit) throws Exception {
        var system = system(schedule("schedules"));
        var player = player(system);
        var scheduler = new emu.grasscutter.server.scheduler.ServerTaskScheduler();
        field(GameServer.class, "scheduler").set(player.server, scheduler);
        var scene = allocate(emu.grasscutter.game.world.Scene.class);
        field(Player.class, "scene").set(player, scene);
        var completed = allocate(emu.grasscutter.game.dungeons.DungeonManager.class);
        field(completed.getClass(), "ended").set(completed, new java.util.concurrent.atomic.AtomicBoolean(true));
        completed.setTowerDungeon(true);
        scene.setDungeonManager(completed);
        var data = player.getTowerData();
        data.lastScheduleId = SCHEDULE_ID;
        data.currentFloorId = 2009;
        data.currentLevel = floorCleared ? 3 : 2;
        data.chamberCheckpoint = !floorCleared;
        var entered = new java.util.ArrayList<Integer>();
        var manager = new TowerManager(player) {
            @Override
            public boolean enterLevel(int point, boolean restart) {
                entered.add(getCurrentLevel());
                return true;
            }
        };
        manager.rememberAbyssTeams(List.of(List.of(11L), List.of(22L)), 0);
        manager.scheduleNextChamber(completed);
        if (exit) manager.leaveChamber();
        for (int tick = 0; tick <= (floorCleared ? 30_000 : 5_000); tick++) scheduler.runTasks();
        assertEquals(exit ? List.of() : List.of(floorCleared ? 4 : 3), entered);
    }

    @Test
    void chamberClearAndLastChamberAdvertiseDifferentContinueActions() throws Exception {
        var dungeon = GameData.getDungeonDataMap().get(4009);
        var stats = new DungeonEndStats(10, 120, 0, DungeonEndReason.COMPLETED);
        var packet = new TowerResult(dungeon, stats, null, 3, true, true, 2010, List.of()).toLevelEndPacket();
        assertEquals(9862, packet.getOpcode());
        var nextChamber = emu.grasscutter.net.proto.TowerLevelEndNotifyOuterClass.TowerLevelEndNotify.parseFrom(packet.getData());
        assertTrue(nextChamber.getIsSuccess());
        assertEquals(1, nextChamber.getContinueState());
        assertEquals(0, nextChamber.getNextFloorId());
        assertEquals(List.of(1, 2, 3), nextChamber.getFinishedStarCondListList());

        var nextFloor = new TowerResult(dungeon, stats, null, 3, false, true, 2010, List.of())
                .toLevelEndPacket();
        assertEquals(9862, nextFloor.getOpcode());
        var nextFloorResult = emu.grasscutter.net.proto.TowerLevelEndNotifyOuterClass.TowerLevelEndNotify.parseFrom(nextFloor.getData());
        assertEquals(2, nextFloorResult.getContinueState());
        assertEquals(2010, nextFloorResult.getNextFloorId());
    }

    @Test
    void refreshesTheMenuDeadlineOnlyOncePerHour() throws Exception {
        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;
        var schedule = schedule("schedules");
        var system = new TowerSystem(null) {
            @Override
            TowerScheduleData getCurrentTowerScheduleData(Date now) {
                return schedule;
            }
        };
        var player = player(system);
        var manager = new TowerManager(player);
        long end = system.getScheduleWindow().endTime().getTime();
        manager.refreshScheduleBrief(end - 2_000);
        manager.refreshScheduleBrief(end - 1_000);
        assertEquals(1, player.briefCount);
        assertEquals(List.of(end / 1000), player.briefFields.get(7));

        manager.refreshScheduleBrief(end);
        assertEquals(2, player.briefCount);
        assertEquals(List.of(end / 1000 + 3600), player.briefFields.get(7));
        assertEquals(List.of(end / 1000), player.briefFields.get(4));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void completionResetRequiresAll36StarsAndOnlyResetsTheClearingPlayer(boolean hourly) throws Exception {
        GAME_OPTIONS.tower.resetOnFullClear = true;
        GAME_OPTIONS.tower.rotate = hourly;
        GAME_OPTIONS.tower.scheduleId = 0;
        var system = system(schedule("schedules"));
        markFixtureScenesScripted(system);
        var winner = new TowerManager(player(system));
        var otherPlayer = new TowerManager(player(system));
        long period = system.rotationPeriod(new Date());
        assertEquals(hourly, period != 0);
        var records = winner.getRecordMap();
        var otherRecords = otherPlayer.getRecordMap();
        otherRecords.get(2009).setLevelStars(901, 2);

        for (int i = 9; i <= 12; i++) {
            var record = new TowerLevelRecord(2000 + i);
            for (int chamber = 1; chamber <= 3; chamber++) {
                record.setLevelStars(i * 100 + chamber, 3);
            }
            record.setFloorStarRewardProgress(9);
            records.put(2000 + i, record);
        }
        records.get(2012).setLevelStars(1203, 2);
        winner.resetCompletedSchedule();
        assertEquals(8, records.get(2012).getStarCount());

        records.get(2012).setLevelStars(1203, 3);
        winner.resetCompletedSchedule();
        assertFalse(records.containsKey(2012));
        assertEquals(0, records.get(2009).getStarCount());
        assertEquals(9, records.get(1008).getStarCount());
        assertEquals(2, otherRecords.get(2009).getStarCount());

        var response = TowerAllDataRsp.parseFrom(new PacketTowerAllDataRsp(system, winner).getData());
        assertEquals(hourly, response.getNextScheduleChangeTime() > Instant.now().getEpochSecond());
        assertEquals(period, winner.getTowerData().lastRotationPeriod);
    }

    @Test
    void personalScheduleExpiresAtTheNextHourlyReset() throws Exception {
        GAME_OPTIONS.tower.scheduleId = 0;
        GAME_OPTIONS.tower.rotate = true;
        GAME_OPTIONS.tower.resetOnFullClear = true;
        var personal = schedule("schedules");
        var system = system(personal);
        var global = schedule("schedules", 46, SCHEDULE_FLOORS);
        GameData.getTowerScheduleDataMap().put(global.getScheduleId(), global);
        markFixtureScenesScripted(system);

        var now = Date.from(Instant.parse("2026-12-02T12:00:00Z"));
        long period = system.rotationPeriod(now);
        var data = new TowerData();
        data.lastScheduleId = personal.getScheduleId();
        data.lastRotationPeriod = period;
        assertSame(personal, system.getPlayerSchedule(data, new Date(period + 3_599_999)));
        assertSame(global, system.getPlayerSchedule(data, new Date(period + 3_600_000)));
    }

    private static TowerScheduleData schedule(String key) {
        return schedule(key, SCHEDULE_ID, SCHEDULE_FLOORS);
    }

    private static TowerScheduleData schedule(String key, int scheduleId, List<Integer> floors) {
        var data =
                JsonUtils.decode(
                        """
{"scheduleId":%d,"entranceFloorId":[1001,1002,1003,1004,1005,1006,1007,1008],
 "%s":[null,{}, {"floorList":[]}, {"floorList":%s}]}
"""
                                .formatted(scheduleId, key, floors),
                        TowerScheduleData.class);
        data.onLoad();
        return data;
    }

    private static TowerSystem system(TowerScheduleData schedule) {
        GameData.getTowerScheduleDataMap().put(schedule.getId(), schedule);
        var system = new TowerSystem(null);
        var config = system.getTowerScheduleConfig();
        config.setScheduleStartTime(new Date(0));
        config.setNextScheduleChangeTime(new Date(2_000_000_000_000L));
        return system;
    }

    private static RecordingPlayer player(TowerSystem system) throws Exception {
        var server = allocate(GameServer.class);
        field(GameServer.class, "towerSystem").set(server, system);
        var player = allocate(RecordingPlayer.class);
        player.server = server;
        return player;
    }

    private static Map<Integer, TowerFloorRecord> records(TowerAllDataRsp response) {
        return response.getTowerFloorRecordListList().stream()
                .collect(Collectors.toMap(TowerFloorRecord::getFloorId, record -> record));
    }

    private void isolate(Map<Integer, ?> resources) {
        originalResources.put(resources, new HashMap<>(resources));
        resources.clear();
    }

    private static Field field(Class<?> type, String name) throws Exception {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        return type.cast(unsafe.allocateInstance(type));
    }

    private static final class RecordingPlayer extends Player {
        private GameServer server;
        private int saves;

        @Override
        public void dropMessage(Object message) {}
        private int briefCount;
        private Map<Integer, List<Object>> briefFields;

        @Override
        public void sendPacket(emu.grasscutter.net.packet.BasePacket packet) {
            if (packet instanceof emu.grasscutter.server.packet.send.PacketTowerBriefDataNotify) {
                briefCount++;
                briefFields = emu.grasscutter.utils.ProtoWire.parse(packet.getData());
            } else {
                super.sendPacket(packet);
            }
        }

        @Override
        public boolean isOnline() { return true; }

        @Override
        public GameServer getServer() {
            return server;
        }

        @Override
        public void save() {
            saves++;
        }
    }
}
