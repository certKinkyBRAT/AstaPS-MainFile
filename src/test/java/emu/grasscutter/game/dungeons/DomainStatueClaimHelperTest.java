package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import org.junit.jupiter.api.Test;

final class DomainStatueClaimHelperTest {
    @Test
    void aStartPacketWithTheDefaultOriginalResinSelectionOnlyOpensTheMenu() {
        var open = GadgetInteractReq.newBuilder()
                .setOpType(InterOpType.InterOpType_INTER_OP_START)
                .setResinCostTypeValue(1)
                .build();
        assertTrue(DomainStatueClaimHelper.shouldOpenUiOnly(open));
    }

    @Test
    void confirmingFragileResinOrPrimogemsSelectsTripleRewards() {
        var claim = GadgetInteractReq.newBuilder().setOpType(InterOpType.InterOpType_INTER_OP_FINISH);
        var fragile = claim.setResinCostTypeValue(6).build();
        var primogems = claim.setResinCostTypeValue(8).build();
        assertFalse(DomainStatueClaimHelper.shouldOpenUiOnly(fragile));
        assertFalse(DomainStatueClaimHelper.shouldOpenUiOnly(primogems));
        assertEquals(DomainStatueClaimHelper.ClaimMode.FRAGILE, DomainStatueClaimHelper.resolve(fragile));
        assertEquals(DomainStatueClaimHelper.ClaimMode.HCOIN, DomainStatueClaimHelper.resolve(primogems));
        assertEquals(3, DomainStatueClaimHelper.resolve(fragile).rollTimes);
        assertEquals(3, DomainStatueClaimHelper.resolve(primogems).rollTimes);
    }
}
