package emu.grasscutter.game.drop;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BossRewardPayoutTest {
    @Test
    void conversionPreservesAverageArtifactXpAndHalvesGemCounts() {
        var random = new Random(847);
        int rolls = 100_000;
        long essence = 0;
        long gems = 0;
        for (int i = 0; i < rolls; i++) {
            essence += BossRewardPayout.roundExpected(15_640, 10_000, random);
            gems += BossRewardPayout.roundExpected(7, 2, random);
        }
        assertEquals(1.564, (double) essence / rolls, 0.01);
        assertEquals(3.5, (double) gems / rolls, 0.01);
        assertTrue(BossRewardPayout.isAscensionGem(104111));
        assertTrue(BossRewardPayout.isAscensionGem(104174));
        assertFalse(BossRewardPayout.isAscensionGem(113093));
    }
}
