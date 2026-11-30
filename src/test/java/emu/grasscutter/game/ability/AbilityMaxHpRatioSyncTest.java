package emu.grasscutter.game.ability;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import emu.grasscutter.data.binout.AbilityModifier;
import emu.grasscutter.data.excels.avatar.AvatarData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.TeamManager;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarFightPropNotifyOuterClass.AvatarFightPropNotify;
import emu.grasscutter.utils.JsonUtils;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class AbilityMaxHpRatioSyncTest {
    @Test
    void applyingAndRemovingAnHpRatioKeepsTheHpFractionAndDoesNotReloadAbilities()
            throws Exception {
        var player = new RecordingPlayer();
        player.setUid(14524);
        var entity = halfHealthAvatar(player);
        var avatar = entity.getAvatar();
        var modifier = JsonUtils.decode(
                "{\"properties\":{\"Actor_MaxHPRatio\":0.04}}", AbilityModifier.class);

        try {
            entity.onAddAbilityModifier(modifier, null, "HpRatio");

            assertEquals(4212f, avatar.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP), 0.01f);
            var packet = player.packets.stream()
                    .filter(p -> p.getOpcode() == PacketOpcodes.AvatarFightPropNotify)
                    .findFirst().orElse(null);
            assertNotNull(packet);
            var props = AvatarFightPropNotify.parseFrom(packet.getData()).getFightPropMapMap();
            assertEquals(4212f, props.get(FightProperty.FIGHT_PROP_MAX_HP.getId()), 0.01f);
            assertEquals(2106f, props.get(FightProperty.FIGHT_PROP_CUR_HP.getId()), 0.01f);

            AbilityMaxHpRatioHelper.onModifierRemoved(null, "HpRatio", entity);
            assertEquals(4050f, avatar.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP), 0.01f);
            assertEquals(2025f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP), 0.01f);
            assertFalse(player.packets.stream().anyMatch(
                    p -> p.getOpcode() == PacketOpcodes.AbilityChangeNotify));
        } finally {
            AbilityMaxHpRatioHelper.clear(entity);
        }
    }

    @Test
    void hymnMirrorsHpWithoutRebuildingStatsOrEchoingTheWieldersBuff() {
        var player = new RecordingPlayer();
        player.setUid(14525);
        var entity = halfHealthAvatar(player);
        var avatar = entity.getAvatar();
        avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK, 321f);
        String weak = "Weapon_Bludnye_Buff_Weak1";
        String strong = "Weapon_Bludnye_Buff_Strong1";
        var weakData = JsonUtils.decode(
                "{\"properties\":{\"Actor_MaxHPRatio\":0.04}}", AbilityModifier.class);
        var strongData = JsonUtils.decode(
                "{\"properties\":{\"Actor_MaxHPRatio\":[0.04,1.75,\"MUL\"]}}", AbilityModifier.class);

        try {
            entity.onAddAbilityModifier(weakData, null, weak);
            assertHp(entity, 4212f);
            entity.onAddAbilityModifier(strongData, null, strong, 21);
            AbilityMaxHpRatioHelper.onModifierRemoved(null, weak, entity);
            assertHp(entity, 4333.5f);

            entity.onAddAbilityModifier(strongData, null, strong, 22);
            AbilityMaxHpRatioHelper.onModifierRemoved(null, strong, entity, 21);
            assertHp(entity, 4333.5f);

            AbilityMaxHpRatioHelper.onModifierRemoved(null, strong, entity, 22);
            assertHp(entity, 4050f);
            assertEquals(321f, avatar.getFightProperty(FightProperty.FIGHT_PROP_CUR_ATTACK));
            assertTrue(player.packets.isEmpty());
        } finally {
            AbilityMaxHpRatioHelper.clear(entity);
        }
    }

    private static void assertHp(EntityAvatar entity, float maxHp) {
        assertEquals(maxHp, entity.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP), 0.01f);
        assertEquals(maxHp / 2f, entity.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP), 0.01f);
    }

    private static EntityAvatar halfHealthAvatar(Player player) {
        var data = JsonUtils.decode(
                """
                {"id":10000140,"name":"Vodyanitsa","hpBase":4050,"fetters":[],
                 "skillDepot":{"id":11401,"skills":[],"talents":[0]}}
                """, AvatarData.class);
        data.getSkillDepot().onLoad();
        var avatar = new Avatar(data);
        avatar.setOwner(player);
        var entity = new EntityAvatar(null, avatar);
        player.getTeamManager().getActiveTeam().add(entity);
        avatar.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 2025f);
        return entity;
    }

    private static class RecordingPlayer extends Player {
        private final TeamManager team = new TeamManager(this);
        final CopyOnWriteArrayList<BasePacket> packets = new CopyOnWriteArrayList<>();

        @Override
        public TeamManager getTeamManager() {
            return team;
        }

        @Override
        public boolean hasSentLoginPackets() {
            return true;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            packets.add(packet);
        }
    }
}
