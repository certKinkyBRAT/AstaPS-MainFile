package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.systems.ReliquaryState;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetReliquaryOfferPurchaseInfoNotifyOuterClass.GetReliquaryOfferPurchaseInfoNotify;

/** Reports extraction progress for a permanent schedule without a deadline or usage counters. */
public class PacketReliquaryOfferDataNotify extends BasePacket {
    public PacketReliquaryOfferDataNotify(ReliquaryState.Transmuter state) {
        super(PacketOpcodes.ReliquaryOfferDataNotify);
        int whole = (int) Math.floor(state.progress);
        setData(
                GetReliquaryOfferPurchaseInfoNotify.newBuilder()
                        .setOfferingProgress(whole)
                        .setOfferingProgressExtra((float) (state.progress - whole))
                        .setScheduleId(ReliquaryState.Transmuter.SCHEDULE_ID));
    }

    public PacketReliquaryOfferDataNotify(ReliquaryState.Transmuter state, boolean ignored) {
        this(state);
    }
}
