package emu.grasscutter.game.world;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import java.util.HashSet;
import java.util.Set;

public final class OceanidCombat {
    public static final int BOSS_CONFIG_ID = 769026;
    public static final int FLOWER_CONFIG_ID = 769054;
    private static final int FIRST_PLATFORM_CONFIG_ID = 769001;
    private static final int LAST_PLATFORM_CONFIG_ID = 769009;

    private OceanidCombat() {}

    public static boolean isBoss(GameEntity entity) {
        return entity instanceof EntityMonster monster
                && monster.getScene().getId() == 3
                && monster.getGroupId() == WorldBossSpawnHelper.OCEANID_GROUP
                && monster.getConfigId() == BOSS_CONFIG_ID
                && monster.getEntityTypeId() == 20050101;
    }

    public static boolean isMimic(EntityMonster monster) {
        int template = monster.getEntityTypeId();
        return monster.getGroupId() == WorldBossSpawnHelper.OCEANID_GROUP
                && template >= 20050200 && template < 20051000;
    }

    public static boolean isPlatformConfig(int configId) {
        return configId >= FIRST_PLATFORM_CONFIG_ID && configId <= LAST_PLATFORM_CONFIG_ID;
    }

    /** Tracks Lua spawn batches on the serial Oceanid event queue. */
    public static final class WaveProgress {
        private final Set<Integer> mimics = new HashSet<>();
        private int stage;
        private int selectedTiles;
        private int acknowledgedTiles;

        public synchronized void reset() {
            stage = 0;
            selectedTiles = 0;
            acknowledgedTiles = 0;
            mimics.clear();
        }

        public synchronized boolean beginBatch(int stage, int configId, int firstTile, int secondTile) {
            if (stage < 1 || stage > 5 || !isPlatformConfig(configId)) return false;
            int tiles = tileBit(firstTile) | (stage >= 3 ? tileBit(secondTile) : 0);
            int tile = tileBit(configId - FIRST_PLATFORM_CONFIG_ID + 1);
            if ((tiles & tile) == 0) return false;
            if (this.stage != stage) {
                reset();
                this.stage = stage;
            }
            if ((acknowledgedTiles & tile) != 0) return false;
            selectedTiles = tiles;
            acknowledgedTiles |= tile;
            return true;
        }

        public synchronized void addMimic(int entityId) {
            if (stage > 0) mimics.add(entityId);
        }

        public synchronized boolean onMimicDeath(int stage, int entityId) {
            // Consume only the death of a mimic spawned in this wave. Several already-dead
            // entities can otherwise all see the boss as the only living group member.
            return this.stage == stage && mimics.remove(entityId) && mimics.isEmpty()
                    && selectedTiles != 0 && selectedTiles == acknowledgedTiles;
        }

        private static int tileBit(int tile) {
            return tile >= 1 && tile <= 9 ? 1 << (tile - 1) : 0;
        }
    }

    static float remainingHpRatio(int checkerState) {
        return switch (checkerState) {
            case 203 -> 0.875f;
            case 204 -> 0.75f;
            case 901 -> 0.5f;
            case 902 -> 0.25f;
            case 903 -> 0f;
            default -> 1f;
        };
    }

    public static void onGadgetState(EntityGadget checker, int previousState, int state) {
        if (checker.getGroupId() != WorldBossSpawnHelper.OCEANID_GROUP) return;
        var scene = checker.getScene();
        if (state == 901 && WorldBossSpawnHelper.isOceanidPlatform(checker.getGroupId(), checker.getGadgetId())) {
            var vars = scene.getScriptManager().getVariables(checker.getGroupId());
            int stage = vars.getOrDefault("stage", 0);
            var encounter = scene.getEntityByConfigId(BOSS_CONFIG_ID, checker.getGroupId());
            if (stage < 1 || stage > 5 || !isBoss(encounter)) return;
            int ticks = Math.max(1, 4000 / Math.max(1, Configuration.GAME_INFO.tickRateMs));
            scene.getScheduler().scheduleDelayedTask(() -> {
                if (scene.getEntities().get(checker.getId()) == checker && checker.getState() == 901
                        && vars.getOrDefault("stage", 0) == stage
                        && scene.getEntities().get(encounter.getId()) == encounter && encounter.isAlive()) {
                    checker.updateState(0);
                }
            }, ticks);
            return;
        }
        if (checker.getConfigId() != 769010 || remainingHpRatio(state) >= remainingHpRatio(previousState)) return;
        var boss = scene.getEntityByConfigId(BOSS_CONFIG_ID, checker.getGroupId());
        if (!isBoss(boss) || !boss.isAlive()) return;

        // The authored checker drives each wave and the client animation. Apply its HP milestones
        // here as well, since the client does not consistently report the attached LoseHP action.
        float current = boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
        float target = boss.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * remainingHpRatio(state);
        if (current > target) {
            boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, target);
            scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(boss, FightProperty.FIGHT_PROP_CUR_HP));
        }
        if (target == 0f) {
            // The death event is queued behind this Lua action. Run the usual death path on the next tick.
            scene.getScheduler().scheduleDelayedTask(() -> {
                if (scene.getEntities().get(boss.getId()) == boss
                        && boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) == 0f) {
                    scene.killEntity(boss);
                }
            }, 1);
        }
    }
}
