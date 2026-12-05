package emu.grasscutter.game.world;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;

public final class OceanidCombat {
    private OceanidCombat() {}

    public static boolean isBoss(GameEntity entity) {
        return entity instanceof EntityMonster monster
                && monster.getScene().getId() == 3
                && monster.getGroupId() == WorldBossSpawnHelper.OCEANID_GROUP
                && monster.getConfigId() == 769026
                && monster.getEntityTypeId() == 20050101;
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
            int ticks = Math.max(1, 4000 / Math.max(1, Configuration.GAME_INFO.tickRateMs));
            scene.getScheduler().scheduleDelayedTask(() -> {
                if (scene.getEntities().get(checker.getId()) == checker && checker.getState() == 901
                        && vars.getOrDefault("stage", 0) == stage) checker.updateState(0);
            }, ticks);
            return;
        }
        if (checker.getConfigId() != 769010 || remainingHpRatio(state) >= remainingHpRatio(previousState)) return;
        var boss = scene.getEntityByConfigId(769026, checker.getGroupId());
        if (!isBoss(boss) || !boss.isAlive()) return;

        // The authored checker drives each wave and the client animation. Apply its HP milestones
        // here as well, since the client does not consistently report the attached LoseHP action.
        float current = boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
        float target = boss.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * remainingHpRatio(state);
        if (current <= target) return;
        boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, target);
        scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(boss, FightProperty.FIGHT_PROP_CUR_HP));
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
