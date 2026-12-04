package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.StoreItemChangeNotifyOuterClass.StoreItemChangeNotify;
import emu.grasscutter.net.proto.StoreTypeOuterClass.StoreType;
import java.util.Collection;

public class PacketStoreItemChangeNotify extends BasePacket {

    private PacketStoreItemChangeNotify() {
        super(PacketOpcodes.StoreItemChangeNotify);
    }

    public PacketStoreItemChangeNotify(GameItem item) {
        this();

        StoreItemChangeNotify.Builder proto =
                StoreItemChangeNotify.newBuilder()
                        .setStoreType(StoreType.StoreType_STORE_PACK)
                        .addItemList(item.toProto());

        this.setData(proto);
    }

    public PacketStoreItemChangeNotify(Collection<GameItem> items) {
        this(items, StoreItemChangeNotify._ChangeReason._ChangeReason_OTHERS);
    }

    public PacketStoreItemChangeNotify(
            Collection<GameItem> items, StoreItemChangeNotify._ChangeReason reason) {
        this();

        StoreItemChangeNotify.Builder proto =
                StoreItemChangeNotify.newBuilder()
                        .setStoreType(StoreType.StoreType_STORE_PACK)
                        .setReason(reason);

        items.forEach(item -> proto.addItemList(item.toProto()));

        this.setData(proto);
    }
}
