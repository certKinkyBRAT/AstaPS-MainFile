package emu.grasscutter.game.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.config.ConfigGlobalCombat;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.TestWorld;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.AbilityInvocationsNotifyOuterClass.AbilityInvocationsNotify;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class AbilityModifierForwardingTest {
    private ConfigGlobalCombat previousCombat;
    private RecordingPlayer host;
    private RecordingPlayer guest;
    private TestWorld world;
    private TestWorld.TestScene scene;
    private final InvokeHandler<AbilityInvokeEntry> handler =
            new InvokeHandler<>(PacketAbilityInvocationsNotify.class);
    private final AbilityInvokeEntry modifier = AbilityInvokeEntry.newBuilder()
            .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_MODIFIER_CHANGE)
            .build();
    private final AbilityInvokeEntry other = AbilityInvokeEntry.newBuilder()
            .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_OVERRIDE_PARAM)
            .build();

    @BeforeAll
    static void initScripts() throws Exception {
        ScriptLoader.init();
    }

    @BeforeEach
    void setUp() {
        previousCombat = GameData.getConfigGlobalCombat();
        host = new RecordingPlayer();
        guest = new RecordingPlayer();
        world = TestWorld.create(host);
        scene = new TestWorld.TestScene(world, 40509, SceneType.SCENE_DUNGEON) {
            @Override
            public void broadcastPacket(BasePacket packet) {
                getPlayers().forEach(player -> player.sendPacket(packet));
            }

            @Override
            public void broadcastPacketToOthers(Player sender, BasePacket packet) {
                getPlayers().stream().filter(player -> player != sender)
                        .forEach(player -> player.sendPacket(packet));
            }
        };
        scene.getPlayers().add(host);
        host.setScene(scene);
    }

    @AfterEach
    void restoreResources() {
        GameData.setConfigGlobalCombat(previousCombat);
    }

    @Test
    void soloPlayerDoesNotReceiveItsOwnModifierChange() {
        handler.addEntry(ForwardType.ForwardType_FORWARD_TO_ALL, modifier);
        handler.addEntry(ForwardType.ForwardType_FORWARD_TO_HOST, modifier);
        handler.update(host);
        assertTrue(host.sent.isEmpty());
    }

    @Test
    void coopKeepsModifierOrderForGuestsAndDeliversOtherEntriesToSender() throws Exception {
        guest.setWorld(world);
        guest.setScene(scene);
        scene.getPlayers().add(guest);
        handler.addEntry(ForwardType.ForwardType_FORWARD_TO_ALL, modifier);
        handler.addEntry(ForwardType.ForwardType_FORWARD_TO_ALL, other);
        handler.update(host);
        assertEquals(List.of(other), entries(host.sent.getFirst()));
        assertEquals(List.of(modifier, other), entries(guest.sent.getFirst()));

        handler.addEntry(ForwardType.ForwardType_FORWARD_TO_HOST, modifier);
        handler.update(guest);
        assertEquals(List.of(modifier), entries(host.sent.getLast()));
    }

    private static List<AbilityInvokeEntry> entries(BasePacket packet) throws Exception {
        return AbilityInvocationsNotify.parseFrom(packet.getData()).getInvokesList();
    }

    private static class RecordingPlayer extends Player {
        final List<BasePacket> sent = new ArrayList<>();

        @Override
        public void sendPacket(BasePacket packet) {
            sent.add(packet);
        }
    }
}
