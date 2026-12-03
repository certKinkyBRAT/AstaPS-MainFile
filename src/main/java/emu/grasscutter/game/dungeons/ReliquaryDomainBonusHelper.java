package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.dungeons.enums.DungeonSubType;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

final class ReliquaryDomainBonusHelper {
    private static final int SANCTIFYING_ESSENCE = 105003;
    private static final int SANCTIFYING_UNCTION = 105002;
    private static final int SANCTIFYING_ELIXIR = 105005;

    private ReliquaryDomainBonusHelper() {}

    static int prepareRewards(DungeonManager dungeon, List<GameItem> rewards) {
        MaterialDomainTripleHelper.multiplyRewards(dungeon, rewards);
        if (dungeon.getDungeonData().getSubType() != DungeonSubType.DUNGEON_SUB_RELIQUARY) {
            return 0;
        }

        rewards.removeIf(item -> item.getItemId() == SANCTIFYING_ELIXIR);
        int convertedExp = replaceLowRarityArtifacts(rewards);
        if (convertedExp == 0 && rewards.stream().noneMatch(item ->
                item.getItemId() == SANCTIFYING_ESSENCE || item.getItemId() == SANCTIFYING_UNCTION)) {
            var random = ThreadLocalRandom.current();
            rewards.add(new GameItem(SANCTIFYING_ESSENCE, random.nextInt(6, 13)));
            rewards.add(new GameItem(SANCTIFYING_UNCTION, random.nextInt(7, 11)));
        }
        return convertedExp;
    }

    static int replaceLowRarityArtifacts(List<GameItem> rewards) {
        int convertedExp = 0;
        for (var iterator = rewards.iterator(); iterator.hasNext(); ) {
            GameItem item = iterator.next();
            if (item.getItemType() != ItemType.ITEM_RELIQUARY) continue;
            if (item.getItemData().getRankLevel() == 1) {
                int baseExp = item.getItemData().getBaseConvExp();
                if (baseExp <= 0) {
                    throw new IllegalArgumentException("Missing artifact XP for " + item.getItemId());
                }
                convertedExp = Math.addExact(convertedExp, Math.multiplyExact(baseExp, item.getCount()));
                iterator.remove();
            } else {
                item.rollDomainStartingSubstats();
            }
        }
        return convertedExp;
    }
}
