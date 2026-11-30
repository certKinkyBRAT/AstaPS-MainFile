package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.proto.TowerCurLevelRecordChangeNotifyOuterClass.TowerCurLevelRecordChangeNotify;
import emu.grasscutter.net.proto.TowerCurLevelRecordOuterClass.TowerCurLevelRecord;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.utils.ProtoWire;
import java.io.ByteArrayOutputStream;

public class PacketTowerCurLevelRecordChangeNotify extends BasePacket {
    // Write default values explicitly using the generated 7.2 field numbers.
    private static final int CUR_LEVEL_RECORD =
            TowerCurLevelRecordChangeNotify.CUR_LEVEL_RECORD_FIELD_NUMBER;


    /** Clears the client's "challenge in progress" banner (the "continue challenge?" prompt). */
    public static PacketTowerCurLevelRecordChangeNotify empty() {
        PacketTowerCurLevelRecordChangeNotify packet =
                new PacketTowerCurLevelRecordChangeNotify();
        ByteArrayOutputStream record = new ByteArrayOutputStream();
        ProtoWire.writeTag(record, TowerCurLevelRecord.IS_EMPTY_FIELD_NUMBER, 0);
        ProtoWire.writeVarint(record, 1);
        ByteArrayOutputStream notify = new ByteArrayOutputStream();
        ProtoWire.writeBytes(notify, CUR_LEVEL_RECORD, record.toByteArray());
        packet.setData(notify.toByteArray());
        return packet;
    }

    private PacketTowerCurLevelRecordChangeNotify() {
        super(PacketOpcodes.TowerCurLevelRecordChangeNotify);
    }

    public PacketTowerCurLevelRecordChangeNotify(int curFloorId, int curLevelIndex) {
        this(curFloorId, curLevelIndex, true, null);
    }

    public PacketTowerCurLevelRecordChangeNotify(
            int curFloorId, int curLevelIndex, boolean isUpperPart) {
        this(curFloorId, curLevelIndex, isUpperPart, null);
    }

    public PacketTowerCurLevelRecordChangeNotify(
            int curFloorId, int curLevelIndex, boolean isUpperPart, Player player) {
        super(PacketOpcodes.TowerCurLevelRecordChangeNotify);

        var data = player == null
                ? TowerCurLevelRecord.newBuilder()
                        .setCurFloorId(curFloorId).setCurLevelIndex(curLevelIndex).setIsUpperPart(isUpperPart)
                        .build()
                : player.getTowerManager().buildChamberRecord(curFloorId, curLevelIndex, isUpperPart);
        ByteArrayOutputStream record = new ByteArrayOutputStream();
        record.writeBytes(data.toByteArray());
        if (!isUpperPart) {
            // Include the explicit false so a client merging records clears the previous upper-half flag.
            ProtoWire.writeUint32Force(record, TowerCurLevelRecord.IS_UPPER_PART_FIELD_NUMBER, 0);
        }

        ByteArrayOutputStream notify = new ByteArrayOutputStream();
        ProtoWire.writeBytes(notify, CUR_LEVEL_RECORD, record.toByteArray());
        this.setData(notify.toByteArray());
    }
}
