package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.command.commands.TeamCommand;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AvatarTeamAllDataNotifyOuterClass.AvatarTeamAllDataNotify;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class BackupPartyPresetTest {
    @Test
    void createCommandAddsFifthSlotAndAllocatorReusesDeletedSlots() throws Exception {
        var player = new RecordingPlayer();
        var command = new TeamCommand().createCommandLine(null, player);
        assertEquals(0, command.execute("create"));
        var update = AvatarTeamAllDataNotify.parseFrom(player.update.getData());
        assertTrue(update.containsAvatarTeamMap(5));
        assertEquals(java.util.List.of(5), update.getBackupAvatarTeamOrderListList());
        assertEquals(1, update.getCurAvatarTeamId());
        assertEquals(1, player.saves);

        for (int id = 6; id <= GameConstants.MAX_TEAMS; id++) {
            assertEquals(id, player.manager.addNewCustomTeam());
        }
        assertEquals(0, player.manager.addNewCustomTeam());
        assertEquals(GameConstants.MAX_TEAMS, player.manager.getTeams().size());
        player.manager.removeCustomTeam(7);
        assertEquals(7, player.manager.addNewCustomTeam());
    }

    private static final class RecordingPlayer extends Player {
        private final TeamManager manager = new TeamManager(this);
        private BasePacket update;
        private int saves;

        @Override public TeamManager getTeamManager() { return manager; }
        @Override public void save() { saves++; }
        @Override public void sendPacket(BasePacket packet) { update = packet; }
    }
}
