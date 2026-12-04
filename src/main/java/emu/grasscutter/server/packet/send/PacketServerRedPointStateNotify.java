package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ServerRedPointStateNotifyOuterClass.ServerRedPointStateNotify;

public final class PacketServerRedPointStateNotify extends BasePacket {
    // ServerRedPointIdExcelConfigData maps the transmuter guide (554000) to bit 396.
    private static final int TRANSMUTER_GUIDE_BIT = 396;

    public PacketServerRedPointStateNotify() {
        super(PacketOpcodes.ServerRedPointStateNotify);
        var state = ServerRedPointStateNotify.newBuilder().setClientVersion("7.2");
        int wordIndex = TRANSMUTER_GUIDE_BIT / Integer.SIZE;
        for (int i = 0; i < wordIndex; i++) {
            state.addCompletedWords(0);
        }
        state.addCompletedWords(1 << (TRANSMUTER_GUIDE_BIT % Integer.SIZE));
        setData(state);
    }
}
