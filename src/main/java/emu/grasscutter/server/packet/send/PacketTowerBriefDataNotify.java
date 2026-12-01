package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.tower.TowerSystem.ScheduleWindow;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.utils.ProtoWire;
import emu.grasscutter.utils.helpers.DateHelper;
import java.io.ByteArrayOutputStream;

public final class PacketTowerBriefDataNotify extends BasePacket {
    public PacketTowerBriefDataNotify(int scheduleId, ScheduleWindow window, boolean entranceCleared) {
        super(PacketOpcodes.TowerBriefDataNotify);
        // 7.2 command 8853 shares these fields with the full tower response under different tags.
        var data = new ByteArrayOutputStream();
        ProtoWire.writeUint32(data, 4, DateHelper.getUnixTime(window.startTime()));
        if (!emu.grasscutter.game.tower.TowerSystem.isCompletionResetEnabled()) {
            ProtoWire.writeUint32(data, 7, DateHelper.getUnixTime(window.endTime()));
            ProtoWire.writeUint32(data, 10, DateHelper.getUnixTime(window.endTime()));
        }
        ProtoWire.writeUint32(data, 13, scheduleId);
        ProtoWire.writeBool(data, 14, entranceCleared);
        setData(data.toByteArray());
    }
}
