package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.managers.mapmark.MapMark;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.MapMarkPointOuterClass.MapMarkPoint;
import emu.grasscutter.net.proto.MarkMapRspOuterClass.MarkMapRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.util.Map;

public class PacketMarkMapRsp extends BasePacket {

    public PacketMarkMapRsp(Map<String, MapMark> mapMarks) {
        this(mapMarks, Retcode.RET_SUCC);
    }

    public PacketMarkMapRsp(Map<String, MapMark> mapMarks, Retcode retcode) {
        super(PacketOpcodes.MarkMapRsp);

        var proto = MarkMapRsp.newBuilder();
        proto.setRetcode(retcode.getNumber());

        if (mapMarks != null) {
            for (MapMark mapMark : mapMarks.values()) {
                var markPoint = MapMarkPoint.newBuilder();
                markPoint.setSceneId(mapMark.getSceneId());
                markPoint.setName(mapMark.getName());
                markPoint.setPos(mapMark.getPosition().toProto());
                markPoint.setPointType(mapMark.getMapMarkPointType());
                markPoint.setFromType(mapMark.getMapMarkFromType());
                markPoint.setMonsterId(mapMark.getMonsterId());
                markPoint.setQuestId(mapMark.getQuestId());
                markPoint.setMapLayerId(mapMark.getMapLayerId());

                proto.addMarkList(markPoint.build());
            }
        }
        var wavebinder = emu.grasscutter.data.GameData.getMonsterDataMap().containsKey(25134601)
                ? emu.grasscutter.game.world.WorldBossSpawnHelper.getPatchedBossSpawn(
                        emu.grasscutter.game.world.WorldBossSpawnHelper.WAVEBINDER_GROUP)
                : null;
        if (wavebinder != null) {
            proto.addMarkList(MapMarkPoint.newBuilder()
                    .setSceneId(3)
                    .setName("Wavebinder")
                    .setPos(wavebinder.position.toProto())
                    .setMonsterId(wavebinder.monsterId)
                    .setMapLayerId(emu.grasscutter.game.world.WorldBossSpawnHelper.WAVEBINDER_MAP_LAYER)
                    .setPointType(emu.grasscutter.net.proto.MapMarkPointTypeOuterClass
                            .MapMarkPointType.MapMarkPointType_MONSTER)
                    .setFromType(emu.grasscutter.net.proto.MapMarkFromTypeOuterClass
                            .MapMarkFromType.MapMarkFromType_MONSTER));
        }
        this.setData(proto.build());
    }
}
