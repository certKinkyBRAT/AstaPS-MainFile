package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.tower.TowerAbyssFix;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerEnterLevelReqOuterClass.TowerEnterLevelReq;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.TowerEnterLevelReq)
public class HandlerTowerEnterLevelReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var player = session.getPlayer();
        var req = TowerEnterLevelReq.parseFrom(payload == null ? new byte[0] : payload);
        int enterPoint = req.getEnterPointId() > 0 ? req.getEnterPointId() : 45;
        var tower = player.getTowerManager();
        if (!TowerAbyssFix.isInTowerDungeon(player)) TowerAbyssFix.rememberEntry(player);
        TowerAbyssFix.rememberEnterPoint(player, enterPoint);
        tower.enterLevel(enterPoint, req.getIsRestartFloor());
    }
}
