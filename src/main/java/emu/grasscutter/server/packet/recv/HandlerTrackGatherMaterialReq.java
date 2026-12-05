package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.world.OpenWorldSpawnHelper;
import emu.grasscutter.game.world.SpecialtyMaterialTrackHelper;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.TrackGatherMaterialReqOuterClass.TrackGatherMaterialReq;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.TrackGatherMaterialReq)
public final class HandlerTrackGatherMaterialReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = TrackGatherMaterialReq.parseFrom(payload);
        if (session.getPlayer() != null && OpenWorldSpawnHelper.isLocalSpecialty(request.getMaterialId())) {
            SpecialtyMaterialTrackHelper.trackFromInventory(
                    session.getPlayer(), request.getMaterialId(), request.getSource());
        }
    }
}
