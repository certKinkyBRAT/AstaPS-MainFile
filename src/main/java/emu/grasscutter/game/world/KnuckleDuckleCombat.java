package emu.grasscutter.game.world;

import emu.grasscutter.config.Configuration;
import emu.grasscutter.data.binout.AbilityModifier.AbilityModifierAction;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityDisappearNotify;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

public final class KnuckleDuckleCombat {
    private static final String BOSS_STATE = "_ABILITY_Gastrobot_State_";
    private static final String DEVICE_STATE = "_ABILITY_RoboDuck_State_";
    private static final String SHIELD_BREAK = "_ABILITY_Gastrobot_ShieldBreak_";
    private static final String SHRINK_WARD_ABILITY = "RoboDuck_Explode_FollowBullet";
    private static final String DEVICE_IMPACT_STATE = "AstaPS_StampingDeviceCommitted";
    private static final float IMPACT_PENDING = 1f;
    private static final float IMPACT_SETTLED = 2f;
    private static final int DEVICE_COUNT = 5;
    private static final int WARD_HIT = 21;
    private static final int IMPACT_PROJECTILE_ID = 42410012;
    private static final float CONTACT_RADIUS = 3f;
    private static final Map<EntityMonster, Phase> phases = new WeakHashMap<>();

    static final class Phase {
        private int spawnedSlots;
        private int ward = 100;

        int reserveSlot(int authoredSlot) {
            int slot = authoredSlot < 0 ? Integer.numberOfTrailingZeros(~spawnedSlots) : authoredSlot;
            if (ward == 0 || slot >= DEVICE_COUNT || (spawnedSlots & (1 << slot)) != 0) return -1;
            spawnedSlots |= 1 << slot;
            return slot;
        }

        int applyDeviceImpact() {
            ward = Math.max(0, ward - WARD_HIT);
            return ward;
        }
    }

    private KnuckleDuckleCombat() {}

    public static boolean ownsStampingDamage(GameEntity target, String abilityName) {
        return WorldBossSpawnHelper.isKnuckleArenaBoss(target) && SHRINK_WARD_ABILITY.equals(abilityName);
    }

    public static boolean isSummonModifier(GameEntity entity, String modifierName) {
        return WorldBossSpawnHelper.isKnuckleArenaBoss(entity) && modifierName != null
                && modifierName.startsWith("Gastrobot_StageChange_Summon");
    }

    public static boolean isDevice(GameEntity entity) {
        return entity instanceof EntityMonster monster
                && WorldBossSpawnHelper.isKnuckleStampingDevice(monster.getEntityTypeId())
                && WorldBossSpawnHelper.isKnuckleArenaBoss(monster.getScene().getEntities().get(monster.getOwnerEntityId()));
    }

    public static synchronized Position reserveDeviceSpawn(EntityMonster boss, Ability ability,
            AbilityModifierAction action, Position position) {
        var phase = phases.computeIfAbsent(boss, ignored -> new Phase());
        int slot = phase.reserveSlot(summonSlot(ability, action));
        if (slot < 0) return null;

        if (position.computeDistance(boss.getPosition()) <= 35d) return position;
        double angle = 2d * Math.PI * slot / DEVICE_COUNT;
        var center = boss.getPosition();
        return new Position(center.getX() + (float) Math.cos(angle) * 8f, center.getY() + 2f,
                center.getZ() + (float) Math.sin(angle) * 8f);
    }

    private static int summonSlot(Ability ability, AbilityModifierAction action) {
        if (ability == null || ability.getData() == null || ability.getData().modifiers == null) return -1;
        for (int slot = 0; slot < DEVICE_COUNT; slot++) {
            var modifier = ability.getData().modifiers.get("Gastrobot_StageChange_Summon" + (slot + 1));
            if (modifier == null || modifier.onRemoved == null) continue;
            for (var selector : modifier.onRemoved) {
                if (containsAction(selector.successActions, action) || containsAction(selector.failActions, action)) {
                    return slot;
                }
            }
        }
        return -1;
    }

    private static boolean containsAction(AbilityModifierAction[] actions, AbilityModifierAction expected) {
        if (actions == null) return false;
        for (var action : actions) if (action == expected) return true;
        return false;
    }

    public static void onGlobalValue(GameEntity entity, String key, float previous, float value) {
        if (DEVICE_STATE.equals(key) && value == 2f && isDevice(entity)) {
            activate((EntityMonster) entity, false);
        } else if (BOSS_STATE.equals(key) && value == 1f && previous != 1f
                && WorldBossSpawnHelper.isKnuckleArenaBoss(entity)) {
            clearDevices((EntityMonster) entity);
        }
    }

    public static void onModifierAdded(GameEntity target, String name) {
        if (WorldBossSpawnHelper.isKnuckleArenaBoss(target) && "Gastrobot_Pose_Normal".equals(name)) {
            clearDevices((EntityMonster) target);
            return;
        }
        if (!isDevice(target)) return;
        if ("RoboDuck_Explode_FollowBullet_NoticeOwner".equals(name)) {
            confirmDeviceImpact((EntityMonster) target);
            return;
        }
        if ("RoboDuck_Explode_Die".equals(name)) {
            finishDeviceWhenInContact((EntityMonster) target);
            return;
        }
        // The original client handler sets this modifier after Electro-Charged or
        // Lunar-Charged fills the meter. Destroying the device uses the same action.
        if ("RoboDuck_Interact_Action".equals(name) || "RoboDuck_Interact_ShockFull".equals(name)) {
            activate((EntityMonster) target, false);
        }
    }

    /** The native device death action lists monster templates in configIdArray. */
    public static boolean finishDeviceKillAction(GameEntity target, int[] configIds) {
        if (configIds == null || !isDevice(target)
                || Arrays.stream(configIds).noneMatch(id -> id == target.getEntityTypeId())) return false;
        finishDeviceWhenInContact((EntityMonster) target);
        return true;
    }

    private static synchronized void finishDeviceWhenInContact(EntityMonster device) {
        var owner = device.getScene().getEntities().get(device.getOwnerEntityId());
        if (!(owner instanceof EntityMonster boss)) return;
        if (isInContact(device, boss)) settle(boss, device, phases.get(boss));
        else activate(device, false);
    }

    private static synchronized void confirmDeviceImpact(EntityMonster device) {
        var owner = device.getScene().getEntities().get(device.getOwnerEntityId());
        if (owner instanceof EntityMonster boss) settle(boss, device, phases.get(boss));
    }

    /** Returns true when the hit belongs to the device counterattack and is settled here. */
    public static boolean onReportedHit(GameEntity target, GameEntity attacker) {
        if (!WorldBossSpawnHelper.isKnuckleArenaBoss(target)) return false;
        var device = resolveImpactDevice(attacker, target.getScene());
        if (device == null || device.getOwnerEntityId() != target.getId()) return false;
        if (attacker == device && (!isInContact(device, target)
                || device.getGlobalAbilityValues().getOrDefault(DEVICE_IMPACT_STATE, 0f) != IMPACT_PENDING)) {
            return false;
        }
        confirmDeviceImpact(device);
        return true;
    }

    public static void onBossImpactModifier(GameEntity target, String modifierName, int sourceId) {
        if (!"RoboDuck_Explode_FollowBullet_NoticeTarget_Normal".equals(modifierName)
                && !"RoboDuck_Explode_FollowBullet_NoticeTarget_SubHurt".equals(modifierName)) return;
        var device = resolveImpactDevice(target.getScene().getEntities().get(sourceId), target.getScene());
        if (WorldBossSpawnHelper.isKnuckleArenaBoss(target)
                && device != null && device.getOwnerEntityId() == target.getId()) confirmDeviceImpact(device);
    }

    private static EntityMonster resolveImpactDevice(GameEntity attacker, Scene scene) {
        if (attacker instanceof EntityClientGadget projectile && projectile.getGadgetId() == IMPACT_PROJECTILE_ID) {
            attacker = scene.getEntities().get(projectile.getOwnerEntityId());
            if (!isDevice(attacker)) attacker = scene.getEntities().get(projectile.getPropOwnerEntityId());
        } else if (attacker instanceof EntityGadget projectile && projectile.getGadgetId() == IMPACT_PROJECTILE_ID) {
            attacker = projectile.getOwner();
        }
        return isDevice(attacker) ? (EntityMonster) attacker : null;
    }

    private static boolean isInContact(GameEntity attacker, GameEntity boss) {
        return attacker.getPosition().computeDistance(boss.getPosition()) <= CONTACT_RADIUS;
    }

    public static void afterDeviceDamage(EntityMonster device, int attackerId) {
        if (!isDevice(device) || attackerId == 0) return;
        var attacker = device.getScene().getEntities().get(attackerId);
        if (attacker == null || !(attacker.getTrueOwner() instanceof EntityAvatar)) return;
        float health = device.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
        if (health <= device.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * 0.01001f) {
            // Pyro and other direct damage can destroy the device. Back up the client
            // HP-threshold action when a hit reaches the bottom of its Limbo bar.
            activate(device, true);
        }
    }

    private static synchronized void activate(EntityMonster device, boolean startExplosion) {
        var scene = device.getScene();
        if (!(scene.getEntities().get(device.getOwnerEntityId()) instanceof EntityMonster boss)
                || !boss.isAlive()) return;
        var phase = phases.get(boss);
        if (phase == null || phase.ward == 0
                || device.getGlobalAbilityValues().putIfAbsent(DEVICE_IMPACT_STATE, IMPACT_PENDING) != null) return;

        if (startExplosion) scene.broadcastPacket(new PacketServerGlobalValueChangeNotify(device, DEVICE_STATE, 2f));
        int ticks = Math.max(1, 1500 / Math.max(1, Configuration.GAME_INFO.tickRateMs));
        scene.getScheduler().scheduleDelayedTask(() -> checkImpactContact(boss, device, phase), ticks);
    }

    private static synchronized void checkImpactContact(EntityMonster boss, EntityMonster device, Phase phase) {
        var scene = boss.getScene();
        if (phases.get(boss) != phase || phase.ward == 0 || !boss.isAlive()
                || scene.getEntities().get(boss.getId()) != boss
                || scene.getEntities().get(device.getId()) != device
                || device.getGlobalAbilityValues().getOrDefault(DEVICE_IMPACT_STATE, 0f) != IMPACT_PENDING) return;
        // The timer is a position check only. The native flight or projectile must reach the boss.
        boolean projectileContact = scene.getEntities().values().stream().anyMatch(entity ->
                entity instanceof EntityClientGadget client && client.getGadgetId() == IMPACT_PROJECTILE_ID
                        && isOwnedDeviceProjectile(client, device.getId()) && isInContact(client, boss)
                || entity instanceof EntityGadget gadget && gadget.getGadgetId() == IMPACT_PROJECTILE_ID
                        && isOwnedDeviceProjectile(gadget, device.getId()) && isInContact(gadget, boss));
        if (projectileContact || isInContact(device, boss)) {
            settle(boss, device, phase);
            return;
        }
        scene.getScheduler().scheduleDelayedTask(() -> checkImpactContact(boss, device, phase), 2);
    }

    private static synchronized void settle(EntityMonster boss, EntityMonster device, Phase phase) {
        var scene = boss.getScene();
        var previousImpact = device.getGlobalAbilityValues().put(DEVICE_IMPACT_STATE, IMPACT_SETTLED);
        boolean firstSettlement = !Float.valueOf(IMPACT_SETTLED).equals(previousImpact);
        if (firstSettlement && phase != null && phases.get(boss) == phase && phase.ward > 0
                && boss.isAlive() && scene.getEntities().get(boss.getId()) == boss) {
            int remainingWard = phase.applyDeviceImpact();
            float hp = boss.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
            boss.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP,
                    Math.max(1f, hp - boss.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * 0.05f));
            scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(boss, FightProperty.FIGHT_PROP_CUR_HP));
            if (remainingWard == 0 && boss.getGlobalAbilityValues().getOrDefault(SHIELD_BREAK, 0f) != 2f) {
                boss.getGlobalAbilityValues().put(SHIELD_BREAK, 2f);
                scene.broadcastPacket(new PacketServerGlobalValueChangeNotify(boss, SHIELD_BREAK, 2f));
            }
        }
        if (firstSettlement && scene.getEntities().get(device.getId()) == null) {
            scene.broadcastPacket(new PacketSceneEntityDisappearNotify(device, VisionType.VisionType_VISION_REMOVE));
        }
        removeSpentDevice(device);
    }

    private static void removeSpentDevice(EntityMonster device) {
        var scene = device.getScene();
        // The explosion has already played. VISION_DIE can leave the animation model active.
        scene.removeEntity(device, VisionType.VisionType_VISION_REMOVE);
        var projectiles = scene.getEntities().values().stream()
                .filter(entity -> isOwnedDeviceProjectile(entity, device.getId())).toList();
        for (var projectile : projectiles) {
            if (projectile instanceof EntityClientGadget client && client.getOwner() != null) {
                client.getOwner().getTeamManager().getGadgets().remove(client);
            }
            scene.removeEntity(projectile, VisionType.VisionType_VISION_REMOVE);
        }
    }

    private static boolean isOwnedDeviceProjectile(GameEntity entity, int deviceId) {
        if (entity instanceof EntityClientGadget gadget) {
            return isDeviceProjectile(gadget.getGadgetId())
                    && (gadget.getOwnerEntityId() == deviceId || gadget.getPropOwnerEntityId() == deviceId);
        }
        return entity instanceof EntityGadget gadget && isDeviceProjectile(gadget.getGadgetId())
                && gadget.getOwner() != null && gadget.getOwner().getId() == deviceId;
    }

    private static boolean isDeviceProjectile(int gadgetId) {
        return gadgetId == 42410011 || gadgetId == 42410012;
    }

    public static synchronized void clearDevices(EntityMonster boss) {
        phases.remove(boss);
        var scene = boss.getScene();
        scene.getEntities().values().stream()
                .filter(entity -> entity instanceof EntityMonster device && device.getOwnerEntityId() == boss.getId()
                        && WorldBossSpawnHelper.isKnuckleStampingDevice(device.getEntityTypeId()))
                .map(EntityMonster.class::cast).toList().forEach(KnuckleDuckleCombat::removeSpentDevice);
    }
}
