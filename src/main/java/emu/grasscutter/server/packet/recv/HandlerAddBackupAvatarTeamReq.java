package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAddBackupAvatarTeamRsp;

@Opcodes(PacketOpcodes.AddBackupAvatarTeamReq)
public class HandlerAddBackupAvatarTeamReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int id = session.getPlayer().getTeamManager().addNewCustomTeam();
        session.send(new PacketAddBackupAvatarTeamRsp(id == 0 ? Retcode.RET_FAIL : Retcode.RET_SUCC));
    }
}
