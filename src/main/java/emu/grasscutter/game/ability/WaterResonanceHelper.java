/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  emu.grasscutter.Grasscutter
 *  emu.grasscutter.game.avatar.Avatar
 *  emu.grasscutter.game.entity.EntityAvatar
 *  emu.grasscutter.game.entity.GameEntity
 *  emu.grasscutter.game.player.Player
 *  emu.grasscutter.game.props.ElementType
 *  emu.grasscutter.game.props.FightProperty
 *  emu.grasscutter.net.packet.BasePacket
 *  emu.grasscutter.server.packet.send.PacketAvatarFightPropNotify
 *  emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify
 *  it.unimi.dsi.fastutil.ints.IntSet
 */
package emu.grasscutter.game.ability;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import it.unimi.dsi.fastutil.ints.IntSet;

public final class WaterResonanceHelper {
    private static final float HP_BONUS = 0.25f;
    private static final ThreadLocal<Boolean> IN_APPLY = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private WaterResonanceHelper() {
    }

    public static boolean hasWaterResonance(Player player) {
        if (player == null || player.getTeamManager() == null) {
            return false;
        }
        IntSet intSet = player.getTeamManager().getTeamResonances();
        return intSet != null && intSet.contains(ElementType.Water.getTeamResonanceId());
    }

    public static float maxHpMultiplier(Avatar avatar) {
        var player = avatar.getPlayer();
        return hasWaterResonance(player) && isOnActiveTeam(player, avatar) ? 1f + HP_BONUS : 1f;
    }

    public static void refresh(Player player) {
        if (player == null || player.getTeamManager() == null) {
            return;
        }
        try {
            for (EntityAvatar entityAvatar : player.getTeamManager().getActiveTeam()) {
                if (entityAvatar == null || entityAvatar.getAvatar() == null) continue;
                entityAvatar.getAvatar().recalcStats(true);
            }
        }
        catch (Throwable throwable) {
            Grasscutter.getLogger().warn("WaterResonance refresh failed: {}", (Object)throwable.toString());
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public static void afterRecalc(Avatar avatar) {
        if (avatar == null || Boolean.TRUE.equals(IN_APPLY.get())) {
            return;
        }
        float multiplier = maxHpMultiplier(avatar);
        if (multiplier == 1f) return;
        IN_APPLY.set(Boolean.TRUE);
        try {
            float f;
            float f2 = avatar.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
            float f3 = avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
            if (f2 <= 1.0f || Float.isNaN(f2)) {
                return;
            }
            float f4 = f2 * multiplier;
            float f5 = f = f3 > 0.0f ? f3 / f2 : 1.0f;
            if (f > 1.0f) {
                f = 1.0f;
            }
            float f6 = f4 * f;
            avatar.setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, f4);
            avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, f6);
        }
        catch (Throwable throwable) {
            Grasscutter.getLogger().warn("WaterResonance afterRecalc failed: {}", (Object)throwable.toString());
        }
        finally {
            IN_APPLY.set(Boolean.FALSE);
        }
    }

    private static boolean isOnActiveTeam(Player player, Avatar avatar) {
        for (EntityAvatar entityAvatar : player.getTeamManager().getActiveTeam()) {
            if (entityAvatar == null || entityAvatar.getAvatar() == null || entityAvatar.getAvatar().getGuid() != avatar.getGuid()) continue;
            return true;
        }
        return false;
    }

}

