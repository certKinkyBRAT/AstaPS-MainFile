package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.google.gson.Gson;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.net.proto.GadgetAutoPickDropInfoNotifyOuterClass.GadgetAutoPickDropInfoNotify;
import emu.grasscutter.server.packet.send.PacketGadgetAutoPickDropInfoNotify;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

final class DomainClaimRewardsTest {
    private static GameItem item(String json, int count) {
        return new GameItem(new Gson().fromJson(json, ItemData.class), count);
    }

    @Test
    void tripleClaimShowsOneXpCardAndPreservesDistinctArtifacts() throws Exception {
        String xp = """
                {"id":102,"itemType":"ITEM_VIRTUAL"}
                """;
        String artifact = """
                {"id":60210,"itemType":"ITEM_RELIQUARY","rankLevel":2}
                """;
        var first = item(artifact, 1);
        var second = item(artifact, 1);
        var rewards = new ArrayList<>(List.of(item(xp, 200), first, item(xp, 100), second));

        DomainStatueDropService.groupStackableRewards(rewards);

        var packet = GadgetAutoPickDropInfoNotify.parseFrom(
                new PacketGadgetAutoPickDropInfoNotify(rewards).getData());
        assertEquals(3, packet.getItemListCount());
        assertEquals(300, packet.getItemList(0).getMaterial().getCount());
        assertSame(first, rewards.get(1));
        assertSame(second, rewards.get(2));
    }

    @Test
    void oneStarArtifactsContributeTheirExactEnhancementXp() {
        String artifact = """
                {"id":60110,"itemType":"ITEM_RELIQUARY","rankLevel":1,"baseConvExp":420}
                """;
        String xp = """
                {"id":102,"itemType":"ITEM_VIRTUAL"}
                """;
        var adventureExp = item(xp, 100);
        var rewards = new ArrayList<>(List.of(item(artifact, 1), adventureExp, item(artifact, 1)));

        assertEquals(840, ReliquaryDomainBonusHelper.replaceLowRarityArtifacts(rewards));
        assertEquals(List.of(adventureExp), rewards);
    }
}
