package emu.grasscutter.game.tower;

import static emu.grasscutter.config.Configuration.GAME_INFO;
import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.tower.TowerFloorData;
import emu.grasscutter.data.excels.tower.TowerLevelData;
import emu.grasscutter.game.dungeons.*;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.InventoryGrantBuilder;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass.PropChangeReason;
import emu.grasscutter.net.proto.TowerCurLevelRecordOuterClass.TowerCurLevelRecord;
import emu.grasscutter.net.proto.TowerTeamOuterClass.TowerTeam;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import lombok.*;

public class TowerManager extends BasePlayerManager {
    /** Let the first-half HUD finish before replacing the active team. */
    private static final int MID_HALF_TRANSITION_SECONDS = 5;
    public static final int HALF_TRANSITION_CUTSCENE = 9999; // Cs_Common_BlackScreen_Convert

    private static final List<DungeonSettleListener> towerDungeonSettleListener =
            List.of(new TowerDungeonSettleListener());

    private int currentPossibleStars = 0;
    @Getter private boolean inProgress;
    @Getter private int currentTimeLimit;
    private boolean forceChamberOneOnEnter;
    /**
     * After "reconfigure team", Lua must not ActiveChallenge again — that restarts the timer and blocks
     * the in-dungeon team UI (logs show getCurLevelStars resume with remaining≈full).
     */
    @Getter private boolean awaitingTeamReconfigure;
    /** Last chamber star count computed while a challenge was still available. */
    private int lastSettledStars = 0;
    private long nextBriefUpdate;

    public void refreshScheduleBrief(long now) {
        if (now < nextBriefUpdate) return;
        var system = player.getServer().getTowerSystem();
        var date = new Date(now);
        var schedule = system.getPlayerSchedule(getTowerData().lastScheduleId, date);
        if (schedule == null) {
            nextBriefUpdate = now + 60_000;
            return;
        }
        var window = system.getScheduleWindow(date);
        nextBriefUpdate = TowerSystem.isCompletionResetEnabled() ? Long.MAX_VALUE : window.endTime().getTime();
        var records = getTowerData().recordMap;
        var entrance = schedule.getEntranceFloorId();
        var lastEntrance = records == null || entrance == null || entrance.isEmpty()
                ? null : records.get(entrance.getLast());
        boolean cleared = GAME_OPTIONS.tower.skipEntranceFloors || (lastEntrance != null && lastEntrance.getStarCount() >= 6);
        player.sendPacket(new PacketTowerBriefDataNotify(schedule.getScheduleId(), window, cleared));
    }
    private Scene clearedChamberScene;
    private TowerCurLevelRecord clearedChamberRecord;

    private record MidHalfTransition(
            Scene scene, int teamId, Position pos, Position rot, List<List<Long>> teams) {}

    private final AtomicReference<MidHalfTransition> midHalfTransition = new AtomicReference<>();

    public boolean isMidHalfTransitionPending() {
        return midHalfTransition.get() != null;
    }
    /**
     * Remaining seconds after the upper half success ({@code TPL_TIME}). Kept on the manager so lower-half
     * {@code ActiveChallenge} cannot fall back to elapsed/~27s if the lua group var is raced.
     */
    @Getter private int abyssCarryRemainingSeconds;

    /**
     * Active ConfigLevelEntity names for this tower run (abyssal moon blessing + floor LevelEntity). Empty outside
     * a tower dungeon handoff.
     */
    @Getter private final List<String> activeLevelEntityConfigs = new ArrayList<>();

    public TowerManager(Player player) {
        super(player);
    }

    public TowerData getTowerData() {
        return this.getPlayer().getTowerData();
    }

    public int getSkipToFloorIndex() {
        int skip = getTowerData().skipToFloorIndex;
        return skip < 9 ? 9 : skip;
    }

    public int getSkipFloorState() {
        return getTowerData().skipFloorState;
    }

    public Map<Integer, Integer> getSkipFloorGrantedRewards() {
        var rewards = getTowerData().skipFloorGrantedRewards;
        return rewards != null ? rewards : Map.of();
    }

    public int getCurrentFloorId() {
        return this.getTowerData().currentFloorId;
    }

    /** floor number: 1 - 12, or 0 when no floor is selected * */
    public int getCurrentFloorNumber() {
        // EntityMonster.recalcStats reads this while scaling tower monsters, and it runs from the
        // constructor - early enough that no floor need be chosen yet. 0 simply scales nothing.
        var floorData = GameData.getTowerFloorDataMap().get(getCurrentFloorId());
        return floorData != null ? floorData.getFloorIndex() : 0;
    }

    public int getCurrentLevelId() {
        var resolved = resolveCurrentLevelData();
        return resolved != null
                ? resolved.getId()
                : this.getTowerData().currentLevelId + this.getTowerData().currentLevel;
    }

    /** form 1-3 */
    public int getCurrentLevel() {
        return this.getTowerData().currentLevel + 1;
    }

    public void onTick() {
        var challenge = player.getScene().getChallenge();
        if (!inProgress || challenge == null || !challenge.inProgress()) return;

        // Check star conditions and notify client if any failed.
        int stars = getCurLevelStars();
        while (stars < currentPossibleStars) {
            int lostStar = currentPossibleStars--;
            notifyStarConditions(lostStar);
        }
    }

    public void onBegin() {
        // onTick() already treats a missing scene challenge as normal; this re-reads it from the
        // scene rather than using the one that triggered the call, so it can be null here too.
        if (awaitingTeamReconfigure) {
            Grasscutter.getLogger()
                    .info(
                            "Tower onBegin ignored uid={} — awaiting team reconfigure",
                            player.getUid());
            return;
        }
        var challenge = player.getScene().getChallenge();
        inProgress = true;
        currentTimeLimit = challenge != null ? challenge.getTimeLimit() : 0;

        // Re-assert the upper half/the lower half when each half's challenge actually starts (client often resets the label).
        notifyCurLevelRecordChange();
        notifyStarConditions(0);

        // Hide the start-key prompt once the challenge is live.
        TowerAbyssFix.clearStartKeyOptions(player);

        // Combat UI: enterLevel / mid-half send CanUseSkill=false (buff select / cutscene).
        // Lua SetIsAllowUseSkill(1) should restore it on worktop start — but mid-half and some
        // floors never hit that path, leaving no attack button. Challenge start = always allow.
        try {
            if (player.getSession() != null) {
                player.sendPacket(new PacketCanUseSkillNotify(true));
            }
        } catch (Throwable ignored) {
            // Best effort — must not abort onBegin.
        }

        // The abyss hands every character a full burst at the start of a chamber.
        this.fillTeamEnergy();
    }

    /**
     * Fills the burst gauge of everyone on the team, as entering a chamber does in the game.
     *
     * <p>Guarded at every step because this runs inside {@link
     * emu.grasscutter.game.dungeons.challenge.WorldChallenge#start()}: throwing here would stop the
     * challenge starting at all, which costs the whole chamber rather than one burst. A depot can be
     * null, and so can its element - the element-less Traveler is the standing example.
     */
    private void fillTeamEnergy() {
        player
                .getTeamManager()
                .getActiveTeam()
                .forEach(
                        entity -> {
                            var depot = entity.getAvatar().getSkillDepot();
                            if (depot == null) return;

                            // Nightsoul characters spend a separate gauge, and addEnergy would top up
                            // an elemental one they never use.
                            var energySkill = depot.getEnergySkillData();
                            if (energySkill != null && energySkill.getSpecialEnergyMin() > 0) {
                                entity.addSpecialEnergy(
                                        entity.getFightProperty(FightProperty.FIGHT_PROP_MAX_SPECIAL_ENERGY));
                                return;
                            }

                            var element = depot.getElementType();
                            if (element == null) return;

                            float max = entity.getFightProperty(element.getMaxEnergyProp());
                            if (max <= 0) return;

                            entity.addEnergy(
                                    max, PropChangeReason.PropChangeReason_PROP_CHANGE_ABILITY, true);
                        });
    }

    public void onEnd() {
        inProgress = false;
    }

    /** Refresh moon-blessing / floor LevelEntity names from excel for the current floor. */
    public void refreshLevelEntityConfigs() {
        activeLevelEntityConfigs.clear();
        activeLevelEntityConfigs.addAll(TowerLevelEntityHelper.resolveActiveConfigNames(player));
        Grasscutter.getLogger()
                .info(
                        "Tower level-entity configs uid={} floor={} configs={}",
                        player.getUid(),
                        getCurrentFloorId(),
                        activeLevelEntityConfigs);
    }

    public void clearLevelEntityConfigs() {
        activeLevelEntityConfigs.clear();
        // Drop chamber card server-buffs when leaving the tower run.
        try {
            player.getBuffManager().clearBuffs();
        } catch (Throwable ignored) {
            // Best effort.
        }
    }

    /** Push LevelEntity abilities to the client after enter / mid-half team swap. */
    public void notifyTowerLevelEntityAbilities() {
        TowerLevelEntityHelper.notifyClient(player);
    }

    public void beginAwaitingTeamReconfigure() {
        awaitingTeamReconfigure = true;
        inProgress = false;
    }

    public void clearAwaitingTeamReconfigure() {
        awaitingTeamReconfigure = false;
    }

    /**
     * Restart the <b>current chamber</b> (not chamber 1). Used by "retry"/"reconfigure team"so a
     * retry on chamber 3 stays on chamber 3. Resets to the upper half with full chamber-start HP/energy.
     */
    public void restartCurrentChamber() {
        int floorId = getTowerData().currentFloorId;
        if (floorId <= 0) return;

        cancelHalfTransition();
        abyssCarryRemainingSeconds = 0;
        inProgress = false;
        currentTimeLimit = 0;
        currentPossibleStars = 3;
        forceChamberOneOnEnter = false;

        // Stay on this chamber; always retry from the upper half.
        getTowerData().abyssTempTeamIndex = 0;
        resetTowerScriptStage();

        try {
            player.getTeamManager().useTemporaryTeam(0);
            TowerAbyssFix.prepareFirstChamber(player);
        } catch (Throwable t) {
            Grasscutter.getLogger()
                    .warn("Tower restartCurrentChamber team reset uid={}: {}", player.getUid(), t.toString());
        }

        player.save();
        Grasscutter.getLogger()
                .info(
                        "Tower restart current chamber uid={} floor={} chamber={}",
                        player.getUid(),
                        floorId,
                        getCurrentLevel());
    }

    /** Clear lua stage/TPL_TIME so the chamber restarts from upper half. */
    private void resetTowerScriptStage() {
        var scene = player.getScene();
        if (scene == null || scene.getScriptManager() == null) return;
        try {
            var sm = scene.getScriptManager();
            for (var group : sm.getCachedGroupInstances().values()) {
                if (group == null || group.getCachedVariables() == null) continue;
                var vars = group.getCachedVariables();
                if (vars.containsKey("stage") || vars.containsKey("TPL_TIME")) {
                    vars.put("stage", 0);
                    vars.put("TPL_TIME", 0);
                }
            }
            sm.resetTowerStageVariables();
        } catch (Throwable t) {
            Grasscutter.getLogger()
                    .warn("Tower reset stage/TPL_TIME uid={}: {}", player.getUid(), t.toString());
        }
    }

    /**
     * @deprecated Prefer {@link #restartCurrentChamber()}. Kept for any old callers.
     */
    public void restartFloorFromChamberOne() {
        restartCurrentChamber();
    }

    private static final int LEVELS_PER_FLOOR = 3;
    private static final int STARS_PER_LEVEL = 3;
    private static final int STARS_PER_FLOOR = LEVELS_PER_FLOOR * STARS_PER_LEVEL;

    public Map<Integer, TowerLevelRecord> getRecordMap() {
        Map<Integer, TowerLevelRecord> recordMap = getTowerData().recordMap;
        if (recordMap == null) {
            recordMap = new HashMap<>();
            getTowerData().recordMap = recordMap;
        }
        syncScheduleProgress(recordMap);
        grantEntranceFloors(recordMap);
        return recordMap;
    }

    public emu.grasscutter.data.excels.tower.TowerScheduleData getCurrentSchedule() {
        var system = player.getServer().getTowerSystem();
        return TowerSystem.isCompletionResetEnabled()
                ? system.getPlayerSchedule(getTowerData().lastScheduleId, new Date())
                : system.getCurrentTowerScheduleData();
    }

    public synchronized void resetCompletedSchedule() {
        if (!TowerSystem.isCompletionResetEnabled() || TowerAbyssFix.isInTowerDungeon(player)) return;
        var records = getRecordMap();
        var schedule = getCurrentSchedule();
        var floors = TowerSystem.getScheduleFloors(schedule);
        if (floors.size() != 4) return;

        for (int floor : floors) {
            var record = records.get(floor);
            int firstLevel = getFirstLevelId(floor);
            if (firstLevel <= 0 || record == null) return;
            for (int i = 0; i < LEVELS_PER_FLOOR; i++) {
                if (record.getLevelStars(firstLevel + i) != STARS_PER_LEVEL
                        || record.isChamberRewardPending(firstLevel + i)) return;
            }
        }

        // Use the same reward claim cursor as the menu so a retry cannot claim a tier twice.
        for (int floor : floors) {
            var record = records.get(floor);
            if (record.getFloorStarRewardProgress() < STARS_PER_FLOOR) claimFloorStarReward(floor);
            if (record.getFloorStarRewardProgress() < STARS_PER_FLOOR) return;
        }

        var system = player.getServer().getTowerSystem();
        var next = system.getNextPersonalSchedule(schedule);
        var nextFloors = TowerSystem.getScheduleFloors(next);
        records.keySet().removeIf(id -> floors.contains(id) || nextFloors.contains(id));
        getTowerData().lastScheduleId = next.getScheduleId();
        getTowerData().lastRotationPeriod = 0;
        clearScheduleRun();
        applySkipFloorUnlock(records, nextFloors, 0);
        player.save();
        nextBriefUpdate = 0;
        refreshScheduleBrief(System.currentTimeMillis());
        player.dropMessage("Spiral Abyss reset after your 36-star clear. Floor Star Rewards were collected.");
    }

    private void clearScheduleRun() {
        var data = getTowerData();
        data.currentFloorId = 0;
        data.currentLevel = 0;
        data.currentLevelId = 0;
        clearAbyssResume();
    }

    /** Apply a timed rotation and its floor skip rewards when the schedule changes. */
    private void syncScheduleProgress(Map<Integer, TowerLevelRecord> recordMap) {
        var towerSystem = player.getServer().getTowerSystem();
        var schedule = getCurrentSchedule();
        if (schedule == null) return;

        int currentId = schedule.getScheduleId();
        int lastId = getTowerData().lastScheduleId;
        long period = towerSystem.rotationPeriod(new Date());
        var data = getTowerData();
        if (lastId == currentId && (period == 0 || data.lastRotationPeriod == period)) return;
        if (lastId == currentId && data.lastRotationPeriod == 0) {
            data.lastRotationPeriod = period;
            player.save();
            return;
        }
        data.lastRotationPeriod = period;

        var scheduleFloorList = TowerSystem.getScheduleFloors(schedule);
        var scheduleFloors = new HashSet<>(scheduleFloorList);
        int previousBest = bestFullStarScheduleFloorIndex(recordMap, scheduleFloors);

        var entrance =
                new HashSet<>(
                        schedule.getEntranceFloorId() != null
                                ? schedule.getEntranceFloorId()
                                : List.of());
        var allowed = new HashSet<Integer>(entrance);
        allowed.addAll(scheduleFloors);

        // Drop schedule-floor progress and any stale floor ids from the previous rotation (e.g. old
        // 11/12). Keep entrance 1-8 records.
        recordMap
                .keySet()
                .removeIf(floorId -> scheduleFloors.contains(floorId) || !allowed.contains(floorId));

        getTowerData().lastScheduleId = currentId;
        clearScheduleRun();

        applySkipFloorUnlock(recordMap, scheduleFloorList, TowerSystem.isCompletionResetEnabled() ? 0 : previousBest);
        player.save();

        Grasscutter.getLogger()
                .info(
                        "Tower schedule progress reset uid={} schedule {} -> {} prevBest={} skipTo={} (cleared {})",
                        player.getUid(),
                        lastId,
                        currentId,
                        previousBest,
                        getTowerData().skipToFloorIndex,
                        scheduleFloors);
    }

    /** Highest schedule floor index (9-12) that currently has a full 9-star clear. */
    private static int bestFullStarScheduleFloorIndex(
            Map<Integer, TowerLevelRecord> recordMap, Set<Integer> scheduleFloors) {
        int best = 0;
        for (int floorId : scheduleFloors) {
            var record = recordMap.get(floorId);
            if (record == null || record.getStarCount() < STARS_PER_FLOOR) continue;
            var floorData = GameData.getTowerFloorDataMap().get(floorId);
            if (floorData == null) continue;
            best = Math.max(best, floorData.getFloorIndex());
        }
        return best;
    }

    /**
     * Unlock skipped floors with full stars (star treasure still claimable) and grant chamber treasure for those
     * chambers. {@code skipToFloorIndex} is what the client uses to open mid-abyss directly.
     */
    private void applySkipFloorUnlock(
            Map<Integer, TowerLevelRecord> recordMap,
            List<Integer> scheduleFloors,
            int previousBestFloorIndex) {
        var data = getTowerData();
        data.skipFloorGrantedRewards = new HashMap<>();
        data.skipFloorState = 1; // CAN_NOT_SKIP
        data.skipToFloorIndex = 9;

        if (scheduleFloors == null || scheduleFloors.isEmpty()) return;

        if (previousBestFloorIndex < 11) {
            recordMap.computeIfAbsent(scheduleFloors.get(0), TowerLevelRecord::new);
            return;
        }

        // TowerSkipFloorExcel: prev 12 → skip through 10 (start 11); prev 11 → skip through 9 (start 10).
        int skipThroughIndex = previousBestFloorIndex >= 12 ? 10 : 9;
        data.skipToFloorIndex = skipThroughIndex + 1;

        var granted = new LinkedHashMap<Integer, Integer>();
        for (int floorId : scheduleFloors) {
            var floorData = GameData.getTowerFloorDataMap().get(floorId);
            if (floorData == null) continue;
            int index = floorData.getFloorIndex();
            if (index < 9) continue;

            if (index <= skipThroughIndex) {
                fillFloorFullStars(recordMap, floorId);
                mergeFirstPassRewards(floorId, granted);
            } else if (index == data.skipToFloorIndex) {
                recordMap.computeIfAbsent(floorId, TowerLevelRecord::new);
            }
        }

        if (!granted.isEmpty()) {
            var items = new ArrayList<emu.grasscutter.game.inventory.GameItem>();
            granted.forEach(
                    (id, count) ->
                            items.add(new emu.grasscutter.game.inventory.GameItem(id, count)));
            player.getInventory()
                    .addItems(items, emu.grasscutter.game.props.ActionReason.TowerSkipFloorReward);
            data.skipFloorGrantedRewards = granted;
            data.skipFloorState = 3; // TAKEN_REWARD (chamber treasure already granted; star treasure still manual)
        } else {
            data.skipFloorState = 2; // HAS_REWARD
        }
    }

    private void fillFloorFullStars(Map<Integer, TowerLevelRecord> recordMap, int floorId) {
        int firstLevelId = getFirstLevelId(floorId);
        if (firstLevelId == 0) return;
        var record = recordMap.computeIfAbsent(floorId, TowerLevelRecord::new);
        if (record.getPassedLevelMap() == null) {
            record.setPassedLevelMap(new HashMap<>());
        }
        for (int i = 0; i < LEVELS_PER_FLOOR; i++) {
            record.setLevelStars(firstLevelId + i, STARS_PER_LEVEL);
        }
        // Leave floorStarRewardProgress at 0 so star treasure can still be claimed.
        record.setFloorStarRewardProgress(0);
    }

    private void mergeFirstPassRewards(int floorId, Map<Integer, Integer> into) {
        int firstLevelId = getFirstLevelId(floorId);
        if (firstLevelId == 0) return;
        var schedule = getCurrentSchedule();
        var floorData = GameData.getTowerFloorDataMap().get(floorId);
        for (int i = 0; i < LEVELS_PER_FLOOR; i++) {
            var levelData = GameData.getTowerLevelDataMap().get(firstLevelId + i);
            int rewardId = TowerRewards.chamberRewardId(schedule, floorData, levelData);
            if (rewardId <= 0) continue;
            var reward = GameData.getRewardDataMap().get(rewardId);
            if (reward == null || reward.getRewardItemList() == null) continue;
            for (var param : reward.getRewardItemList()) {
                if (param == null || param.getId() <= 0 || param.getCount() <= 0) continue;
                into.merge(param.getId(), param.getCount(), Integer::sum);
            }
        }
    }

    /**
     * Hands over entrance floors 1-8 already cleared, so an account starts on the floors that
     * actually rotate.
     *
     * <p>The schedule floors are gated twice: TowerAllDataRsp reports {@code
     * is_finished_entrance_floor} from {@link #canEnterScheduleFloor()}, which wants six stars on
     * the last entrance floor, and each floor's own {@code unlockStarCount} wants six stars on the
     * one before it. Full nine-star records on every entrance floor satisfy both. Turn
     * {@code game.tower.skipEntranceFloors} off to play floors 1-8 for real.
     */
    private void grantEntranceFloors(Map<Integer, TowerLevelRecord> recordMap) {
        if (!GAME_OPTIONS.tower.skipEntranceFloors) return;

        var schedule = getCurrentSchedule();
        if (schedule == null) return;

        var entranceFloors = schedule.getEntranceFloorId();
        if (entranceFloors == null || entranceFloors.isEmpty()) return;

        for (int floorId : entranceFloors) {
            // Levels within a floor are consecutive ids from levelIndex 1, which is the same
            // assumption getCurrentLevelId() makes when it walks the floor.
            int firstLevelId = getFirstLevelId(floorId);
            if (firstLevelId == 0) continue;

            var record = recordMap.computeIfAbsent(floorId, TowerLevelRecord::new);
            if (record.getPassedLevelMap() == null) {
                // A record loaded from a save written before the map existed.
                record.setPassedLevelMap(new HashMap<>());
            }

            // Drop chambers that do not belong to this floor. The old /setprop towerlevel faked the
            // unlock by writing chamber id 0 with six stars, and a save that still carries it would
            // report a chamber that does not exist to the client in passed_level_map.
            record
                    .getPassedLevelMap()
                    .keySet()
                    .removeIf(id -> id < firstLevelId || id >= firstLevelId + LEVELS_PER_FLOOR);

            // Always rewrite the three chambers. A save can hold floorStarRewardProgress=9 with an
            // empty/partial map (UI shows a claimed chest but 0 chamber stars when opened).
            for (int i = 0; i < LEVELS_PER_FLOOR; i++) {
                record.setLevelStars(firstLevelId + i, STARS_PER_LEVEL);
            }
            if (record.getFloorStarRewardProgress() < STARS_PER_FLOOR) {
                record.setFloorStarRewardProgress(STARS_PER_FLOOR);
            }
        }

        // Clearing a floor also opens the next one by giving it an empty record - that is what
        // notifyCurLevelRecordChangeWhenDone does every time. Granting the stars without it leaves
        // the floor after the corridor with no record at all, which is not a state the game can
        // otherwise reach, and the client shows it locked. Skip-floor unlock may already have opened
        // floor 10/11 — only seed floor 9 when nothing schedule-side exists yet.
        boolean hasScheduleRecord =
                recordMap.keySet().stream().anyMatch(id -> {
                    var floor = GameData.getTowerFloorDataMap().get(id);
                    return floor != null && floor.getFloorIndex() >= 9;
                });
        if (!hasScheduleRecord) {
            int firstScheduleFloor =
                    TowerSystem.getNextFloorId(schedule, entranceFloors.getLast());
            if (firstScheduleFloor > 0) {
                recordMap.computeIfAbsent(firstScheduleFloor, TowerLevelRecord::new);
            }
        }
    }

    /** Id of a floor's first chamber, or 0 if the resources do not describe the floor. */
    private static int getFirstLevelId(int floorId) {
        var floorData = GameData.getTowerFloorDataMap().get(floorId);
        if (floorData == null) return 0;
        return GameData.getTowerLevelDataMap().values().stream()
                .filter(x -> x.getLevelGroupId() == floorData.getLevelGroupId() && x.getLevelIndex() == 1)
                .findFirst()
                .map(TowerLevelData::getId)
                .orElse(0);
    }

    public void teamSelect(int floor, List<List<Long>> towerTeams) {
        var floorData = GameData.getTowerFloorDataMap().get(floor);
        if (floorData == null) {
            Grasscutter.getLogger().warn("Tower team select for unknown floor {}", floor);
            return;
        }
        int floorId = floorData.getFloorId();
        // Resume at the first uncleared chamber. Always resetting to chamber 1 after"clear chamber 1, leave, claim rewards"
        // forced a full floor redo and left star treasure / chamber treasure claim state inconsistent for chambers 2 and 3.
        int resumeChamber = getTowerData().chamberCheckpoint && floorId == getCurrentFloorId()
                ? getTowerData().currentLevel : findResumeChamberIndex(floorId);
        if (floorId != getCurrentFloorId()) getTowerData().chamberCheckpoint = false;
        if (resumeChamber <= 0) {
            applyFloorStart(floorId);
            forceChamberOneOnEnter = true;
        } else {
            getTowerData().currentFloorId = floorId;
            getTowerData().currentLevel = resumeChamber;
            getTowerData().currentLevelId = getFirstLevelId(floorId);
            forceChamberOneOnEnter = false;
            resetTowerScriptStage();
        }

        if (getTowerData().entryScene == 0) {
            getTowerData().entryScene = player.getSceneId();
        }

        // The teams the client picked are the whole point of this packet, and every way they can go
        // missing looks identical in game - the overworld team just walks in instead. Say what
        // arrived: no teams at all means the request did not carry them, whereas teams that arrive
        // and then get refused are reported by setupTemporaryTeam.
        Grasscutter.getLogger()
                .info(
                        "Tower team select uid={} floor={}: {} team(s), sizes {}, resumeChamber={}",
                        player.getUid(),
                        floorId,
                        towerTeams.size(),
                        towerTeams.stream().map(List::size).toList(),
                        resumeChamber + 1);

        player.getTeamManager().setupTemporaryTeam(towerTeams);
        rememberAbyssTeams(towerTeams, 0);
        clearAwaitingTeamReconfigure();
    }

    /**
     * First 0-based chamber index without a recorded clear. Returns 0 when the floor is empty or already
     * full (full → restart from chamber 1).
     */
    private int findResumeChamberIndex(int floorId) {
        int firstLevelId = getFirstLevelId(floorId);
        if (firstLevelId == 0) {
            return 0;
        }
        var record = getRecordMap().get(floorId);
        if (record == null || record.getPassedLevelMap() == null || record.getPassedLevelMap().isEmpty()) {
            return 0;
        }
        for (int i = 0; i < LEVELS_PER_FLOOR; i++) {
            if (!record.hasPassedLevel(firstLevelId + i)) {
                return i;
            }
        }
        return 0;
    }

    /** Persist selected abyss teams so a reconnect can rebuild the temporary party. */
    public void rememberAbyssTeams(List<List<Long>> towerTeams, int teamIndex) {
        var data = getTowerData();
        data.abyssTeamGuids = new ArrayList<>();
        if (towerTeams != null) {
            for (var team : towerTeams) {
                data.abyssTeamGuids.add(team == null ? List.of() : new ArrayList<>(team));
            }
        }
        data.abyssTempTeamIndex = teamIndex;
        data.resumeAbyssOnLogin = true;
    }

    public List<List<Long>> getAbyssTeamGuids() {
        var teams = getTowerData().abyssTeamGuids;
        return teams != null ? teams : List.of();
    }

    public int getSelectedTowerBuffId() {
        return getTowerData().selectedTowerBuffId;
    }

    public void clearAbyssResume() {
        clearedChamberScene = null;
        clearedChamberRecord = null;
        var data = getTowerData();
        data.abyssTeamGuids = new ArrayList<>();
        data.abyssTempTeamIndex = -1;
        data.resumeAbyssOnLogin = false;
        data.chamberCheckpoint = false;
        abyssCarryRemainingSeconds = 0;
    }

    public TowerCurLevelRecord getChamberRecordForMenu() {
        if (clearedChamberRecord != null && clearedChamberScene == player.getScene()) return clearedChamberRecord;
        var data = getTowerData();
        if (TowerAbyssFix.isInTowerDungeon(player)
                && (inProgress || isMidHalfTransitionPending() || data.abyssTempTeamIndex > 0)) {
            return buildChamberRecord(getCurrentFloorId(), getCurrentLevel(), data.abyssTempTeamIndex <= 0);
        }
        if (!hasChamberCheckpoint()) {
            return TowerCurLevelRecord.newBuilder().setIsEmpty(true).build();
        }
        return buildChamberRecord(getCurrentFloorId(), getCurrentLevel(), true);
    }

    private boolean hasChamberCheckpoint() {
        return getTowerData().chamberCheckpoint
                && resolveCurrentLevelData() != null && !getAbyssTeamGuids().isEmpty();
    }

    public TowerCurLevelRecord buildChamberRecord(int floorId, int chamber, boolean upper) {
        var record = TowerCurLevelRecord.newBuilder()
                .setCurFloorId(floorId).setCurLevelIndex(chamber).setIsUpperPart(upper);
        var teams = getAbyssTeamGuids();
        for (int i = 0; i < teams.size(); i++) {
            var team = teams.get(i);
            if (team != null && !team.isEmpty()) {
                record.addTowerTeamList(TowerTeam.newBuilder()
                        .setTowerTeamId(i + 1).addAllAvatarGuidList(team));
            }
        }
        if (getSelectedTowerBuffId() > 0) record.addBuffIdList(getSelectedTowerBuffId());
        return record.build();
    }

    public void leaveChamber() {
        clearedChamberScene = null;
        clearedChamberRecord = null;
        var data = getTowerData();
        if (!hasChamberCheckpoint()) {
            clearAbyssResume();
        } else {
            data.abyssTempTeamIndex = 0;
            data.resumeAbyssOnLogin = false;
            data.selectedTowerBuffId = 0;
            data.currentBuffOfferings = new ArrayList<>();
        }
        abyssCarryRemainingSeconds = 0;
        onEnd();
        Grasscutter.getLogger().info("Tower exit uid={} floor={} chamber={} checkpoint={}",
                player.getUid(), getCurrentFloorId(), getCurrentLevel(), data.chamberCheckpoint);
    }

    public void rememberAbyssCarryRemaining(int remainingSeconds) {
        abyssCarryRemainingSeconds = Math.max(0, remainingSeconds);
        Grasscutter.getLogger()
                .info(
                        "Tower carry remaining uid={} remaining={}s",
                        player.getUid(),
                        abyssCarryRemainingSeconds);
    }

    public void clearAbyssCarryRemaining() {
        abyssCarryRemainingSeconds = 0;
    }

    /**
     * Prefer server-tracked remaining for lower-half ActiveChallenge when lua TPL_TIME looks wrong
     * (elapsed / seconds-only / wiped). Returns {@code luaTime} unchanged for a fresh upper half (600).
     */
    public int resolveAbyssChallengeTimeLimit(int luaTimeLimitOrGroupId) {
        // Fresh upper half always starts at full chamber time (typically 600).
        if (luaTimeLimitOrGroupId >= 600) {
            abyssCarryRemainingSeconds = 0;
            return luaTimeLimitOrGroupId;
        }
        int carry = abyssCarryRemainingSeconds;
        if (carry <= 0) {
            return luaTimeLimitOrGroupId;
        }
        // Classic corruption: remaining 9:27 (567) collapsed to :27, or elapsed (~30s) used as limit.
        boolean looksCorrupt =
                luaTimeLimitOrGroupId < 60
                        || (carry - luaTimeLimitOrGroupId) >= 60
                        || luaTimeLimitOrGroupId < carry / 2;
        if (looksCorrupt) {
            Grasscutter.getLogger()
                    .warn(
                            "Tower ActiveChallenge time corrected uid={} lua={} -> carry={}",
                            player.getUid(),
                            luaTimeLimitOrGroupId,
                            carry);
            abyssCarryRemainingSeconds = 0;
            return carry;
        }
        // Lua TPL_TIME looks fine — consume carry anyway so it cannot leak into the next chamber.
        abyssCarryRemainingSeconds = 0;
        return luaTimeLimitOrGroupId;
    }

    /** Rebuild temporary teams after a forced reconnect into an abyss dungeon scene. */
    public void restoreAbyssTeamsOnLogin() {
        var data = getTowerData();
        if (!data.resumeAbyssOnLogin) return;
        if (!TowerAbyssFix.isTowerSceneId(player.getSceneId())) {
            clearAbyssResume();
            return;
        }
        if (data.abyssTeamGuids == null || data.abyssTeamGuids.isEmpty()) {
            clearAbyssResume();
            return;
        }
        try {
            player.getTeamManager().setupTemporaryTeam(data.abyssTeamGuids);
            int index = data.abyssTempTeamIndex >= 0 ? data.abyssTempTeamIndex : 0;
            player.getTeamManager().useTemporaryTeam(index);
            Grasscutter.getLogger()
                    .info(
                            "Tower restored abyss teams on login uid={} teams={} index={}",
                            player.getUid(),
                            data.abyssTeamGuids.size(),
                            index);
        } catch (Throwable t) {
            Grasscutter.getLogger()
                    .warn("Tower failed to restore abyss teams uid={}: {}", player.getUid(), t.toString());
            clearAbyssResume();
        }
    }

    public TowerLevelData getCurrentTowerLevelDataMap() {
        var resolved = resolveCurrentLevelData();
        return resolved != null ? resolved : GameData.getTowerLevelDataMap().get(getCurrentLevelId());
    }

    /** Resolve the current chamber from persisted floor/chamber state. */
    public TowerLevelData resolveCurrentLevelData() {
        int floorId = getTowerData().currentFloorId;
        int chamber = getTowerData().currentLevel + 1;
        if (floorId <= 0 || chamber <= 0) return null;

        TowerFloorData floorData = GameData.getTowerFloorDataMap().get(floorId);
        if (floorData == null) return null;
        return GameData.getTowerLevelDataMap().values().stream()
                .filter(x -> x.getLevelGroupId() == floorData.getLevelGroupId())
                .filter(x -> x.getLevelIndex() == chamber)
                .findFirst()
                .orElse(null);
    }

    /** Reset transient chamber state when a floor becomes active. */
    public void applyFloorStart(int floorId) {
        var floorData = GameData.getTowerFloorDataMap().get(floorId);
        if (floorData == null) {
            Grasscutter.getLogger().warn("Tower applyFloorStart for unknown floor {}", floorId);
            return;
        }
        getTowerData().currentFloorId = floorData.getFloorId();
        getTowerData().currentLevel = 0;
        getTowerData().currentLevelId = getFirstLevelId(floorId);
    }

    /** Recover a save/client state that still points at chamber four of an old floor. */
    public void ensureFloorStateForEnter() {
        if (getTowerData().currentLevel < 3) return;
        int nextFloorId = getNextFloorId();
        if (nextFloorId > 0) {
            applyFloorStart(nextFloorId);
            Grasscutter.getLogger().info(
                    "Tower auto-advanced to next floor uid={} floor={}", player.getUid(), nextFloorId);
        }
    }

    public int getCurrentMonsterLevel() {
        // monsterLevel given in TowerLevelExcelConfigData.json is off by one.
        var levelData = getCurrentTowerLevelDataMap();
        if (levelData != null) {
            return levelData.getMonsterLevel() + 1;
        }
        // Spawning is not worth aborting over a missing row; the floor's own override is the same
        // number the client shows for the floor.
        var floorData = GameData.getTowerFloorDataMap().get(getCurrentFloorId());
        Grasscutter.getLogger()
                .warn("No tower level data for level {}, falling back to the floor level", getCurrentLevelId());
        return floorData != null ? floorData.getOverrideMonsterLevel() : 1;
    }

    /** Undoes a rejected enterLevel and tells the client it failed. */
    private void restoreLevel(int floorId, int level, int levelId) {
        var towerData = getTowerData();
        towerData.currentFloorId = floorId;
        towerData.currentLevel = level;
        towerData.currentLevelId = levelId;
        player.sendPacket(new PacketTowerEnterLevelRsp());
    }

    /** @return false when the enter was rejected and rolled back. */
    public synchronized boolean enterLevel(int enterPointId, boolean restartFloor) {
        getRecordMap(); // Apply a rotation change before restoring saved teams or selecting a chamber.
        if (!player.getTeamManager().hasTemporaryTeam() && !ensureAbyssTemporaryTeams()) {
            player.sendPacket(new PacketTowerEnterLevelRsp());
            return false;
        }
        var towerData = getTowerData();
        int previousFloorId = towerData.currentFloorId;
        int previousLevel = towerData.currentLevel;
        int previousLevelId = towerData.currentLevelId;
        if (towerData.currentLevel >= LEVELS_PER_FLOOR && getNextFloorId() > 0
                && TowerAbyssFix.isInTowerDungeon(player)) {
            applyFloorStart(getNextFloorId());
        } else if (forceChamberOneOnEnter || restartFloor) {
            applyFloorStart(getTowerData().currentFloorId);
        } else {
            ensureFloorStateForEnter();
        }
        var levelData = getCurrentTowerLevelDataMap();
        if (levelData == null) {
            // No level means no dungeon to hand off to; entering would NPE on the way in.
            Grasscutter.getLogger()
                    .warn(
                            "Tower enter level {} on floor {} has no level data",
                            getCurrentLevelId(),
                            getCurrentFloorId());
            restoreLevel(previousFloorId, previousLevel, previousLevelId);
            return false;
        }

        var dungeonId = levelData.getDungeonId();
        var currentScene = player.getScene();
        var active = currentScene != null ? currentScene.getDungeonManager() : null;
        if (!restartFloor && active != null && active.isTowerDungeon() && !active.isEnded()
                && active.getDungeonData().getId() == dungeonId) {
            player.sendPacket(new PacketTowerEnterLevelRsp(getCurrentFloorId(), getCurrentLevel(), towerData.currentBuffOfferings));
            return true;
        }
        if (GameData.getDungeonDataMap().get(dungeonId) == null) {
            restoreLevel(previousFloorId, previousLevel, previousLevelId);
            return false;
        }

        clearAwaitingTeamReconfigure();
        forceChamberOneOnEnter = false;
        if (towerData.entryScene == 0) towerData.entryScene = player.getSceneId();
        // Resolve abyssal moon blessing / floor LevelEntity before handoff so enter-scene ability blocks include them.
        refreshLevelEntityConfigs();
        // Always enter a chamber on the upper-half team + slot 1.
        towerData.abyssTempTeamIndex = 0;
        abyssCarryRemainingSeconds = 0;
        lastSettledStars = 0;
        player.getTeamManager().useTemporaryTeam(0);
        TowerAbyssFix.prepareFirstChamber(player);
        if (!player.getServer()
                .getDungeonSystem()
                .handoffDungeon(player, dungeonId, towerDungeonSettleListener)) {
            restoreLevel(previousFloorId, previousLevel, previousLevelId);
            player.getTeamManager().cleanTemporaryTeam();
            notifyCurLevelRecordChange();
            return false;
        }

        clearedChamberScene = null;
        clearedChamberRecord = null;
        // make sure user can exit dungeon correctly
        player.getScene().setPrevScene(getTowerData().entryScene);
        player.getScene().setPrevScenePoint(enterPointId);

        // Enter-scene packets already went out; re-push abilities so the client attaches moon blessing.
        notifyTowerLevelEntityAbilities();

        if (restartFloor || previousFloorId != getCurrentFloorId()) towerData.chamberCheckpoint = false;
        towerData.resumeAbyssOnLogin = true;
        var buffOfferings = rollCurrentChamberBuffs();
        player
                .getSession()
                .send(
                        new PacketTowerEnterLevelRsp(
                                getTowerData().currentFloorId, getCurrentLevel(), buffOfferings));
        notifyCurLevelRecordChange();
        // stop using skill
        player.getSession().send(new PacketCanUseSkillNotify(false));
        // notify the cond of stars
        currentPossibleStars = 3;
        notifyStarConditions(0);
        Grasscutter.getLogger().info("Tower entered uid={} floor={} chamber={} dungeon={} restartFloor={}",
                player.getUid(), getCurrentFloorId(), getCurrentLevel(), dungeonId, restartFloor);
        return true;
    }

    public void scheduleNextChamber(DungeonManager completed) {
        int floor = getCurrentFloorId();
        int chamber = getCurrentLevel();
        boolean floorCleared = chamber > LEVELS_PER_FLOOR;
        player.getServer().getScheduler().scheduleDelayedTask(() -> {
            synchronized (this) {
                var scene = player.getScene();
                if (scene == null || scene.getDungeonManager() != completed || !completed.isTowerDungeon()
                        || !completed.isEnded() || !getTowerData().resumeAbyssOnLogin
                        || !player.isOnline()) return;
                getRecordMap(); // An hourly rollover invalidates the old checkpoint.
                if (getCurrentFloorId() != floor || getCurrentLevel() != chamber) return;
                if (floorCleared ? !hasNextFloor() : !hasChamberCheckpoint()) return;
                enterLevel(scene.getPrevScenePoint(), false);
            }
        }, secondsToSchedulerDelay(floorCleared ? 30 : 5));
    }

    public void refreshSecondHalfHud() {
        if (getTowerData().abyssTempTeamIndex <= 0) return;
        player.sendPacket(new PacketTowerAllDataRsp(player.getServer().getTowerSystem(), this));
        notifyCurLevelRecordChange();
        notifyStarConditions(0);
    }

    private void notifyStarConditions(int lostStar) {
        var levelData = getCurrentTowerLevelDataMap();
        if (levelData == null) return;

        player.sendPacket(new PacketTowerLevelStarCondNotify(
                getCurrentFloorId(), getCurrentLevel(), levelData, currentPossibleStars, lostStar));
    }

    public void notifyCurLevelRecordChange() {
        boolean upper = getTowerData().abyssTempTeamIndex <= 0;
        player
                .getSession()
                .send(
                        new PacketTowerCurLevelRecordChangeNotify(
                                getTowerData().currentFloorId, getCurrentLevel(), upper, player));
        // Abyss floor banner and resin counter are separate widgets — keep resin visible.
        if (player.getResinManager() != null) {
            player.getResinManager().refreshClientResinUi();
        }
    }

    public int getCurLevelStars() {
        var scene = player.getScene();
        var challenge = scene != null ? scene.getChallenge() : null;
        if (challenge == null) {
            Grasscutter.getLogger()
                    .warn(
                            "getCurLevelStars: no challenge uid={} floor={} level={}, using cached={}",
                            player.getUid(),
                            getCurrentFloorId(),
                            getCurrentLevel(),
                            lastSettledStars);
            return Math.max(0, Math.min(3, lastSettledStars));
        }

        var levelData = getCurrentTowerLevelDataMap();
        if (levelData == null) {
            Grasscutter.getLogger().error("getCurLevelStars: no level data for {}", getCurrentLevelId());
            return 0;
        }

        // After challenge.finish(), scene time keeps ticking. Use finishedTime once done or stars
        // decay to zero by the time the settle listener runs (all floors).
        int elapsed =
                challenge.inProgress()
                        ? Math.max(0, scene.getSceneTimeSeconds() - challenge.getStartedAt())
                        : Math.max(0, challenge.getFinishedTime());
        int timeRemaining = challenge.getTimeLimit() - elapsed;

        // 0-based indexing. "star" = 0 means checking for 1-star conditions.
        int star;
        for (star = 2; star >= 0; star--) {
            var cond = levelData.getCondType(star);
            if (cond == TowerLevelData.TowerCondType.TOWER_COND_CHALLENGE_LEFT_TIME_MORE_THAN) {
                var params = levelData.getTimeCond(star);
                if (params != null && timeRemaining >= params.getMinimumTimeInSeconds()) {
                    break;
                }
            } else if (cond == TowerLevelData.TowerCondType.TOWER_COND_LEFT_HP_GREATER_THAN) {
                var params = levelData.getHpCond(star);
                if (params != null && challenge.getGuardEntityHpPercent() >= params.getMinimumHpPercentage()) {
                    break;
                }
            } else {
                Grasscutter.getLogger()
                        .error(
                                "getCurLevelStars: Tower level {} has no or unknown condition defined for {} stars",
                                getCurrentLevelId(),
                                star + 1);
                continue;
            }
        }
        int result = star + 1;
        lastSettledStars = result;
        Grasscutter.getLogger()
                .info(
                        "getCurLevelStars uid={} level={} remaining={} => {} star(s)",
                        player.getUid(),
                        getCurrentLevelId(),
                        timeRemaining,
                        result);
        return result;
    }

    public void notifyCurLevelRecordChangeWhenDone(int stars) {
        // Premature settle during mid-half must not advance the chamber or flip team index
        // back to the upper half — that cancels applyMidHalfTeamSwap.
        if (isMidHalfTransitionPending()) {
            Grasscutter.getLogger()
                    .warn(
                            "Tower notifyCurLevelRecordChangeWhenDone skipped uid={} - mid-half pending",
                            player.getUid());
            return;
        }

        Map<Integer, TowerLevelRecord> recordMap = this.getRecordMap();
        int currentFloorId = getTowerData().currentFloorId;
        if (!recordMap.containsKey(currentFloorId)) {
            recordMap.put(
                    currentFloorId,
                    new TowerLevelRecord(currentFloorId).setLevelStars(getCurrentLevelId(), stars));
        } else {
            // Only update record if better than previous
            var prevRecord = recordMap.get(currentFloorId);
            int levelId = getCurrentLevelId();
            int prevStars = prevRecord.getLevelStars(levelId);
            if (!prevRecord.hasPassedLevel(levelId) || stars > prevStars) {
                recordMap.put(currentFloorId, prevRecord.setLevelStars(levelId, stars));
            }
        }

        if (player.getScene() != null && (getCurrentLevel() < LEVELS_PER_FLOOR || hasNextFloor())) {
            clearedChamberScene = player.getScene();
            clearedChamberRecord = buildChamberRecord(currentFloorId, getCurrentLevel(), getTowerData().abyssTempTeamIndex <= 0);
        }
        this.getTowerData().currentLevel++;
        getTowerData().chamberCheckpoint = hasNextLevel();
        getTowerData().selectedTowerBuffId = 0;
        // Next chamber always begins on the upper half / team 0.
        getTowerData().abyssTempTeamIndex = 0;

        if (!this.hasNextLevel()) {
            // Unlock the next floor in the record map, but do NOT jump CurLevelRecord onto it.
            // applyFloorStart(next) + notify(next,1) made the client show"continue challenge?"on the next
            // floor and blocked claiming rewards for this floor's remaining star treasure (6/9 after an early 3-star
            // claim, or chambers 2 and 3 after"clear chamber 1, leave, claim").
            var nextFloorId = this.getNextFloorId();
            if (nextFloorId > 0) {
                recordMap.computeIfAbsent(nextFloorId, TowerLevelRecord::new);
            }
            if (nextFloorId == 0 && player.getSession() != null) {
                player.sendPacket(PacketTowerCurLevelRecordChangeNotify.empty());
            }
            Grasscutter.getLogger()
                    .info(
                            "Tower floor cleared uid={} floor={} stars={} nextUnlocked={}",
                            player.getUid(),
                            currentFloorId,
                            recordMap.get(currentFloorId) != null
                                    ? recordMap.get(currentFloorId).getStarCount()
                                    : stars,
                            nextFloorId);
        }
        player.save();
    }

    public boolean hasNextLevel() {
        return getTowerData().currentLevel < 3;
    }

    public int getNextFloorId() {
        return TowerSystem.getNextFloorId(getCurrentSchedule(), getCurrentFloorId());
    }

    public boolean hasNextFloor() {
        return getNextFloorId() > 0;
    }

    private void cancelHalfTransition() {
        if (midHalfTransition.getAndSet(null) != null) {
            player.sendPacket(new PacketCutSceneEndNotify(HALF_TRANSITION_CUTSCENE));
        }
    }

    public void clearEntry() {
        cancelHalfTransition();
        getTowerData().entryScene = 0;
    }

    public boolean canEnterScheduleFloor() {
        Map<Integer, TowerLevelRecord> recordMap = this.getRecordMap();
        if (!recordMap.containsKey(this.player.getServer().getTowerSystem().getLastEntranceFloor())) {
            return false;
        }
        return recordMap
                        .get(this.player.getServer().getTowerSystem().getLastEntranceFloor())
                        .getStarCount()
                >= 6;
    }

    /**
     * Claim every unpaid 3/6/9-star chest the player has earned on this floor. One client click is
     * expected to drain all pending tiers; {@code floorStarRewardProgress} is the claim cursor.
     */
    public synchronized boolean claimFloorStarReward(int floorId) {
        var record = getRecordMap().get(floorId);
        if (record == null) {
            Grasscutter.getLogger().warn("Tower claim stars: no record floor={}", floorId);
            return false;
        }
        var floorData = GameData.getTowerFloorDataMap().get(floorId);
        if (floorData == null) return false;

        int stars = record.getStarCount();
        int claimed = Math.max(0, Math.min(9, record.getFloorStarRewardProgress()));
        claimed = (claimed / 3) * 3;
        if (stars < claimed + 3 || claimed >= 9) {
            Grasscutter.getLogger()
                    .info(
                            "Tower claim stars rejected uid={} floor={} stars={} claimed={}",
                            player.getUid(),
                            floorId,
                            stars,
                            claimed);
            return false;
        }

        var schedule = getCurrentSchedule();
        var totals = new LinkedHashMap<Integer, Integer>();
        int progress = claimed;
        while (progress + 3 <= 9 && stars >= progress + 3) {
            int tier = progress + 3;
            int rewardId = TowerRewards.starRewardId(schedule, floorData, tier);
            if (rewardId <= 0) {
                Grasscutter.getLogger()
                        .warn("Tower claim stars: no rewardId floor={} tier={}", floorId, tier);
                break;
            }
            var reward = GameData.getRewardDataMap().get(rewardId);
            if (reward == null || reward.getRewardItemList() == null) {
                Grasscutter.getLogger()
                        .warn("Tower claim stars: missing RewardExcel id={}", rewardId);
                break;
            }
            boolean hasRewardItems = false;
            for (var param : reward.getRewardItemList()) {
                if (param == null || param.getId() <= 0 || param.getCount() <= 0) continue;
                try {
                    int count = param.getCount();
                    if (param.getId() == 201 || param.getId() == 202) count = Math.multiplyExact(count, 20);
                    totals.merge(param.getId(), count, Math::addExact);
                } catch (ArithmeticException invalidCount) {
                    return false;
                }
                hasRewardItems = true;
            }
            if (!hasRewardItems) break;
            progress = tier;
            Grasscutter.getLogger()
                    .info(
                            "Tower claim stars uid={} floor={} tier={} rewardId={}",
                            player.getUid(),
                            floorId,
                            tier,
                            rewardId);
        }

        if (progress == claimed) return false;

        var grant = new ArrayList<GameItem>();
        try {
            for (var entry : totals.entrySet()) {
                grant.addAll(InventoryGrantBuilder.create(
                        GameData.getItemDataMap().get(entry.getKey()), entry.getValue(), 1));
            }
        } catch (IllegalArgumentException invalidReward) {
            return false;
        }
        if (!player.getInventory().addItems(grant, ActionReason.TowerFloorStarReward).allAccepted()) {
            return false;
        }

        record.setFloorStarRewardProgress(progress);
        player.save();
        return true;
    }

    /** Convert real seconds to {@link emu.grasscutter.server.scheduler.ServerTaskScheduler} delay. */
    private static int secondsToSchedulerDelay(int seconds) {
        return (int) Math.ceilDiv(seconds * 1000L, Math.max(1, GAME_INFO.tickRateMs));
    }

    public void mirrorTeamSetUp(int teamId) {
        var teams = copyTeamGuids(getAbyssTeamGuids());
        if (teams.isEmpty()) {
            ensureAbyssTemporaryTeams();
            teams = copyTeamGuids(getAbyssTeamGuids());
        }
        var transition = new MidHalfTransition(
                player.getScene(), teamId, new Position(resolveChamberBornPos()),
                new Position(resolveChamberBornRot()), teams);
        if (!midHalfTransition.compareAndSet(null, transition)) return;
        getTowerData().abyssTempTeamIndex = teamId;

        // Upper-half challenge often stays inProgress through MirrorTeamSetUp — that keeps the
        // left HUD on "the upper half" and keeps star-timer ticks going. Finish it quietly as success.
        inProgress = false;
        try {
            var scene = player.getScene();
            var challenge = scene != null ? scene.getChallenge() : null;
            if (challenge != null) {
                if (challenge.inProgress()) {
                    challenge.finishSuccessQuiet();
                }
                scene.setChallenge(null);
            }
        } catch (Throwable t) {
            Grasscutter.getLogger()
                    .warn("Tower mid-half end upper challenge uid={}: {}", player.getUid(), t.toString());
        }

        player.sendPacket(new PacketCutsceneBeginNotify(HALF_TRANSITION_CUTSCENE, true));
        notifyCurLevelRecordChange();
        player.getServer().getScheduler().scheduleDelayedTask(() -> {
            if (midHalfTransition.compareAndSet(transition, null)
                    && player.getScene() == transition.scene()) {
                try {
                    if (!applyMidHalfTeamSwap(transition.teamId(), transition.pos(), transition.rot(), transition.teams())) return;
                } finally {
                    player.sendPacket(new PacketCutSceneEndNotify(HALF_TRANSITION_CUTSCENE));
                }
                notifyCurLevelRecordChange();
                player.sendPacket(new PacketCommonPlayerTipsNotify("UI_TOWER_PART_02", 0));
            }
        }, secondsToSchedulerDelay(MID_HALF_TRANSITION_SECONDS));
    }

    private static List<List<Long>> copyTeamGuids(List<List<Long>> teams) {
        if (teams == null || teams.isEmpty()) return new ArrayList<>();
        var out = new ArrayList<List<Long>>(teams.size());
        for (var team : teams) {
            out.add(team == null ? List.of() : new ArrayList<>(team));
        }
        return out;
    }

    /**
     * Rebuild in-memory temporary parties from persisted abyss GUIDs. {@code temporaryTeam} is
     * {@code @Transient} and is often wiped mid-run (logout path / exitDungeon), which made mid-half
     * {@code useTemporaryTeam(1)} NPE or silently fall back to the upper team.
     */
    private boolean ensureAbyssTemporaryTeams(List<List<Long>> fallbackGuids, int teamIndexHint) {
        if (TowerAbyssTeamRestore.ensure(player)) {
            return true;
        }
        if (fallbackGuids != null && !fallbackGuids.isEmpty()) {
            rememberAbyssTeams(fallbackGuids, Math.max(0, teamIndexHint));
            return TowerAbyssTeamRestore.ensure(player);
        }
        return false;
    }

    private boolean ensureAbyssTemporaryTeams() {
        return ensureAbyssTemporaryTeams(null, getTowerData().abyssTempTeamIndex);
    }

    private boolean applyMidHalfTeamSwap(
            int teamId, Position bornPos, Position bornRot, List<List<Long>> fallbackGuids) {
        if (player.getSession() == null || !player.getSession().isActive()) {
            Grasscutter.getLogger()
                    .warn("Tower mid-half aborted uid={}: session inactive", player.getUid());
            return false;
        }

        // Always pin the index to the pending lower team — a premature settle may have reset it to 0.
        getTowerData().abyssTempTeamIndex = teamId;
        getTowerData().resumeAbyssOnLogin = true;

        if (!ensureAbyssTemporaryTeams(fallbackGuids, teamId)) {
            Grasscutter.getLogger()
                    .warn(
                            "Tower mid-half aborted uid={}: cannot rebuild temporaryTeam for teamId={}",
                            player.getUid(),
                            teamId);
            return false;
        }

        if (player.getTeamManager().getTemporaryTeamCount() <= teamId) {
            Grasscutter.getLogger()
                    .warn(
                            "Tower mid-half aborted uid={}: teamId={} but only {} temporary team(s)",
                            player.getUid(),
                            teamId,
                            player.getTeamManager().getTemporaryTeamCount());
            return false;
        }

        player.getPosition().set(bornPos);
        player.getRotation().set(bornRot);
        player.getTeamManager().useTemporaryTeam(teamId);

        // Lower-half chars may still have overworld HP/energy — reset like chamber start.
        TowerAbyssFix.prepareFirstChamber(player);

        var avatar = player.getTeamManager().getCurrentAvatarEntity();
        var scene = player.getScene();
        if (avatar != null && scene != null) {
            avatar.getPosition().set(bornPos);
            avatar.getRotation().set(bornRot);
            scene.broadcastPacket(
                    new PacketSceneEntityDisappearNotify(
                            avatar, VisionType.VisionType_VISION_REPLACE));
            scene.broadcastPacket(
                    new PacketSceneEntityAppearNotify(
                            avatar, VisionType.VisionType_VISION_REPLACE, avatar.getId()));
            player.sendPacket(new PacketSceneEntityAppearNotify(player));
        }

        player.sendPacket(new PacketCanUseSkillNotify(true));
        if (scene != null) {
            scene.broadcastPacket(new PacketScenePlayerLocationNotify(scene));
        }

        this.fillTeamEnergy();
        notifyTowerLevelEntityAbilities();
        notifyStarConditions(0);
        Grasscutter.getLogger().info("Tower mid-half applied uid={} teamId={}", player.getUid(), teamId);
        return true;
    }

    /** Roll and cache the three buff cards for the current chamber. */
    public List<Integer> rollCurrentChamberBuffs() {
        var levelData = getCurrentTowerLevelDataMap();
        var schedule = getCurrentSchedule();
        int scheduleId = schedule != null ? schedule.getScheduleId() : 0;
        var offerings = TowerBuffHelper.rollBuffOfferings(levelData, scheduleId);
        var data = getTowerData();
        data.currentBuffOfferings = new ArrayList<>(offerings);
        data.selectedTowerBuffId = 0;
        return offerings;
    }

    public boolean selectTowerBuff(int towerBuffId) {
        var data = getTowerData();
        if (!TowerBuffHelper.isValidOffering(towerBuffId, data.currentBuffOfferings)) {
            Grasscutter.getLogger()
                    .warn(
                            "Tower buff select rejected uid={} buff={} offerings={}",
                            player.getUid(),
                            towerBuffId,
                            data.currentBuffOfferings);
            return false;
        }
        data.selectedTowerBuffId = towerBuffId;
        int abilityBuffId = TowerBuffHelper.getAbilityBuffId(towerBuffId);
        if (abilityBuffId > 0) {
            boolean applied = player.getBuffManager().addBuff(abilityBuffId);
            Grasscutter.getLogger()
                    .info(
                            "Tower chamber buff applied uid={} towerBuff={} abilityBuff={} ok={}",
                            player.getUid(),
                            towerBuffId,
                            abilityBuffId,
                            applied);
        }
        notifyCurLevelRecordChange();
        return true;
    }

    private Position resolveChamberBornPos() {
        var scene = player.getScene();
        try {
            if (scene != null) {
                var meta = ScriptLoader.getSceneMeta(scene.getId());
                if (meta != null && meta.config != null && meta.config.born_pos != null) {
                    return new Position(meta.config.born_pos);
                }
            }
        } catch (Throwable ignored) {
            // Fall through.
        }
        return new Position(0f, -0.102f, 15.011f);
    }

    private Position resolveChamberBornRot() {
        var scene = player.getScene();
        try {
            if (scene != null) {
                var meta = ScriptLoader.getSceneMeta(scene.getId());
                if (meta != null && meta.config != null && meta.config.born_rot != null) {
                    return new Position(meta.config.born_rot);
                }
            }
        } catch (Throwable ignored) {
            // Fall through.
        }
        return new Position(0f, 180f, 0f);
    }
}
