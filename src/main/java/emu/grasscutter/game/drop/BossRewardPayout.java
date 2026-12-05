package emu.grasscutter.game.drop;

import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** Applies the same conversion to native and configured boss rewards before payment. */
public final class BossRewardPayout {
    private static final int ESSENCE = 105003;
    private static final int ESSENCE_EXP = 10_000;

    private BossRewardPayout() {}

    public static List<GameItem> convert(List<GameItem> drops, RandomGenerator random) {
        var payout = new ArrayList<GameItem>();
        long artifactExp = 0;
        for (var item : drops) {
            if (item.getItemType() == ItemType.ITEM_RELIQUARY) {
                artifactExp += (long) item.getItemData().getBaseConvExp() * item.getCount();
            } else if (isAscensionGem(item.getItemId())) {
                int count = roundExpected(item.getCount(), 2, random);
                if (count > 0) payout.add(new GameItem(item.getItemData(), count));
            } else {
                payout.add(item);
            }
        }
        int existingEssence = payout.stream().filter(item -> item.getItemId() == ESSENCE)
                .mapToInt(GameItem::getCount).sum();
        int essenceCount = essenceCount(artifactExp, existingEssence, random);
        if (essenceCount > 0) DropSystem.appendNativeDrop(ESSENCE, essenceCount, payout);
        return payout;
    }

    static int essenceCount(long artifactExp, int existingEssence, RandomGenerator random) {
        return Math.max(existingEssence == 0 ? 1 : 0, roundExpected(artifactExp, ESSENCE_EXP, random));
    }

    static boolean isAscensionGem(int id) {
        return id >= 104111 && id <= 104174 && id % 10 >= 1 && id % 10 <= 4;
    }

    /** Round probabilistically so the average payout equals the converted XP or gem count. */
    static int roundExpected(long amount, int unit, RandomGenerator random) {
        long remainder = amount % unit;
        return Math.toIntExact(amount / unit + (remainder > 0 && random.nextInt(unit) < remainder ? 1 : 0));
    }
}
