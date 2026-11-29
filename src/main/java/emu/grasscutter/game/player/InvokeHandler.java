package emu.grasscutter.game.player;

import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import java.util.*;

public class InvokeHandler<T> {
    private final List<T> entryListForwardAll;
    private final List<T> entryListForwardAllExceptCur;
    private final List<T> entryListForwardHost;
    private final Class<? extends BasePacket> packetClass;

    public InvokeHandler(Class<? extends BasePacket> packetClass) {
        this.entryListForwardAll = new ArrayList<>();
        this.entryListForwardAllExceptCur = new ArrayList<>();
        this.entryListForwardHost = new ArrayList<>();
        this.packetClass = packetClass;
    }

    public synchronized void addEntry(ForwardType forward, T entry) {
        switch (forward) {
            case ForwardType_FORWARD_TO_ALL -> entryListForwardAll.add(entry);
            case ForwardType_FORWARD_TO_ALL_EXCEPT_CUR,
                    ForwardType_FORWARD_TO_ALL_EXIST_EXCEPT_CUR -> entryListForwardAllExceptCur.add(entry);
            case ForwardType_FORWARD_TO_HOST -> entryListForwardHost.add(entry);
            default -> {}
        }
    }

    public synchronized void update(Player player) {
        var world = player.getWorld();
        var scene = player.getScene();
        if (world == null || scene == null) {
            this.entryListForwardAll.clear();
            this.entryListForwardAllExceptCur.clear();
            this.entryListForwardHost.clear();
            return;
        }

        try {
            if (!entryListForwardAll.isEmpty()) {
                if (entryListForwardAll.stream().anyMatch(this::isClientModifierChange)) {
                    // The reporting client already applied these changes. Keep the original order
                    // for other players, and only echo the entries the sender still needs.
                    if (scene.getPlayerCount() > 1) {
                        scene.broadcastPacketToOthers(player, createPacket(entryListForwardAll));
                    }
                    var forSender = entryListForwardAll.stream()
                            .filter(entry -> !isClientModifierChange(entry))
                            .toList();
                    if (!forSender.isEmpty()) player.sendPacket(createPacket(forSender));
                } else {
                    scene.broadcastPacket(createPacket(entryListForwardAll));
                }
                this.entryListForwardAll.clear();
            }
            if (!entryListForwardAllExceptCur.isEmpty()) {
                scene.broadcastPacketToOthers(player, createPacket(entryListForwardAllExceptCur));
                this.entryListForwardAllExceptCur.clear();
            }
            if (!entryListForwardHost.isEmpty()) {
                var host = world.getHost();
                if (host == player) entryListForwardHost.removeIf(this::isClientModifierChange);
                if (!entryListForwardHost.isEmpty()) host.sendPacket(createPacket(entryListForwardHost));
                this.entryListForwardHost.clear();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private boolean isClientModifierChange(T entry) {
        return packetClass == PacketAbilityInvocationsNotify.class
                && entry instanceof AbilityInvokeEntry invoke
                && invoke.getArgumentType() == AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_MODIFIER_CHANGE;
    }

    private BasePacket createPacket(List<T> entries) throws ReflectiveOperationException {
        return packetClass.getDeclaredConstructor(List.class).newInstance(entries);
    }
}
