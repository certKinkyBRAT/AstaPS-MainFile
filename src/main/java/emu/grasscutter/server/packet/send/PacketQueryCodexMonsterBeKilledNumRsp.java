package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.codex.CodexAnimalData.CountType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.QueryCodexMonsterBeKilledNumRspOuterClass.QueryCodexMonsterBeKilledNumRsp;
import java.util.List;

public class PacketQueryCodexMonsterBeKilledNumRsp extends BasePacket {

    public PacketQueryCodexMonsterBeKilledNumRsp(Player player, List<Integer> codexList) {
        super(PacketOpcodes.QueryCodexMonsterBeKilledNumRsp);
        QueryCodexMonsterBeKilledNumRsp.Builder proto = QueryCodexMonsterBeKilledNumRsp.newBuilder();

        var counts = player.getCodex().getUnlockedAnimal();
        for (int animal : codexList) {
            var count = counts.get(animal);
            if (count == null) continue;

            var entry = GameData.getCodexAnimalDataMap().get(animal);
            boolean captured = entry != null && entry.getCountType() == CountType.CODEX_COUNT_TYPE_CAPTURE;
            proto.addCodexIdList(animal)
                    .addBeKilledNumList(captured ? 0 : count)
                    .addBeCapturedNumList(captured ? count : 0);
        }

        this.setData(proto);
    }
}
