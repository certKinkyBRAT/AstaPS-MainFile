package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import org.junit.jupiter.api.Test;

final class DomainStatueClaimHelperTest {
    @Test
    void anExplicitResinSelectionIsAClaimEvenIfTheClientSendsTheStartOpcode() {
        var open = GadgetInteractReq.newBuilder()
                .setOpType(InterOpType.InterOpType_INTER_OP_START)
                .build();
        assertTrue(DomainStatueClaimHelper.shouldOpenUiOnly(open));

        var claim = open.toBuilder().setResinCostTypeValue(6).build();
        assertFalse(DomainStatueClaimHelper.shouldOpenUiOnly(claim));
        assertEquals(DomainStatueClaimHelper.ClaimMode.FRAGILE, DomainStatueClaimHelper.resolve(claim));
    }
}
