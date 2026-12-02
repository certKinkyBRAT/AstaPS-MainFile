package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.excels.tower.TowerLevelData;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerLevelStarCondDataOuterClass.TowerLevelStarCondData;
import emu.grasscutter.net.proto.TowerLevelStarCondNotifyOuterClass.TowerLevelStarCondNotify;

public class PacketTowerLevelStarCondNotify extends BasePacket {

    /** Sends all conditions when lostStar is zero, or the changed condition on a failure. */
    public PacketTowerLevelStarCondNotify(
            int floorId, int levelIndex, TowerLevelData levelData, int possibleStars, int lostStar) {
        super(PacketOpcodes.TowerLevelStarCondNotify);

        var proto = TowerLevelStarCondNotify.newBuilder().setFloorId(floorId).setLevelIndex(levelIndex);
        for (int star = 1; star <= 3; star++) {
            if (lostStar != 0 && star != lostStar) continue;
            int index = star - 1;
            var threshold = switch (levelData.getCondType(index)) {
                case TOWER_COND_CHALLENGE_LEFT_TIME_MORE_THAN -> {
                    var time = levelData.getTimeCond(index);
                    yield time == null ? null : time.getMinimumTimeInSeconds();
                }
                case TOWER_COND_LEFT_HP_GREATER_THAN -> {
                    var hp = levelData.getHpCond(index);
                    yield hp == null ? null : hp.getMinimumHpPercentage();
                }
                default -> null;
            };
            if (threshold == null) continue;
            proto.addCondDataList(TowerLevelStarCondData.newBuilder()
                    .setStarCondIndex(star)
                    .setCondValue(threshold)
                    .setIsFail(star > possibleStars));
        }

        this.setData(proto.build());
    }
}
