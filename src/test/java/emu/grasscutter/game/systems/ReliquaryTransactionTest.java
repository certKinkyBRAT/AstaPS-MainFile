package emu.grasscutter.game.systems;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.reliquary.ReliquaryAffixData;
import emu.grasscutter.data.excels.reliquary.ReliquaryMainPropData;
import emu.grasscutter.data.excels.reliquary.ReliquarySetData;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.DeleteReliquarySetSchemeReqOuterClass.DeleteReliquarySetSchemeReq;
import emu.grasscutter.net.proto.GetReliquarySetSchemeRspOuterClass.GetReliquarySetSchemeRsp;
import emu.grasscutter.net.proto.GetReliquaryDustReqOuterClass.GetReliquaryDustReq;
import emu.grasscutter.net.proto.GetReliquaryDustSelectReqOuterClass.GetReliquaryDustSelectReq;
import emu.grasscutter.net.proto.GetReliquaryOfferingReqOuterClass.GetReliquaryOfferingReq;
import emu.grasscutter.net.proto.GetReliquaryOfferingRspOuterClass.GetReliquaryOfferingRsp;
import emu.grasscutter.net.proto.GetReliquaryLockGeneralOptionRspOuterClass.GetReliquaryLockGeneralOptionRsp;
import emu.grasscutter.net.proto.GetReliquaryPurchaseReqOuterClass.GetReliquaryPurchaseReq;
import emu.grasscutter.net.proto.GetReliquaryPurchaseRspOuterClass.GetReliquaryPurchaseRsp;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.ReliquaryReforgeDataNotifyOuterClass.ReliquaryReforgeDataNotify;
import emu.grasscutter.net.proto.ReliquaryFilterStateNotifyOuterClass.ReliquaryFilterStateNotify;
import emu.grasscutter.net.proto.ReliquaryFilterStateSaveNotifyOuterClass.ReliquaryFilterStateSaveNotify;
import emu.grasscutter.net.proto.SetEquipLockStateBatchReqOuterClass.SetEquipLockStateBatchReq;
import emu.grasscutter.net.proto.SetReliquaryDefaultSchemeReqOuterClass.SetReliquaryDefaultSchemeReq;
import emu.grasscutter.net.proto.SetReliquaryLockGeneralOptionReqOuterClass.SetReliquaryLockGeneralOptionReq;
import emu.grasscutter.net.proto.SetReliquaryLockGeneralOptionRspOuterClass.SetReliquaryLockGeneralOptionRsp;
import emu.grasscutter.net.proto.StoreItemChangeNotifyOuterClass.StoreItemChangeNotify;
import emu.grasscutter.net.proto.Uint32PairOuterClass.Uint32Pair;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.BooleanSupplier;

@ExtendWith(ServerResourceFixture.class)
@ResourceLock("GameData")
final class ReliquaryTransactionTest {
    private RecordingPlayer player;
    private Field configField;
    private Object previousConfig;
    private ItemData previousElixir;

    @BeforeEach
    void setup() throws Exception {
        var config = new ReliquaryConfig();
        config.options.put(1, new ReliquaryConfig.LockOption("GENERAL_LOCK", EquipType.EQUIP_RING, List.of(30)));
        config.options.put(5, new ReliquaryConfig.LockOption(
                "ANY_EQUIP_TYPE_ADD_PROP_GENERAL_LOCK", null, List.of(20, 22)));
        config.constants.put(
                "CONST_VALUE_COMPOUND_SPE_RELIQUARY_PARAMS_1",
                List.of("220109", "2", "2", "105005", "1;1;2;4;3", "14"));
        config.constants.put(
                "CONST_VALUE_COMPOUND_SPE_RELIQUARY_PARAMS_2",
                List.of(
                        "5",
                        "5",
                        "25",
                        "100",
                        "1",
                        "0;0;0;0;4;5;6;7;10;11;12;13;18;19;20;21;30;31;32;33;50"));
        config.constants.put(
                "CONST_VALUE_COMPOUND_SPE_RELIQUARY_PARAMS_3",
                List.of("13", "105002,0.5;105003,2"));
        configField = ReliquaryConfig.class.getDeclaredField("instance");
        configField.setAccessible(true);
        previousConfig = configField.get(null);
        configField.set(null, config);
        previousElixir =
                GameData.getItemDataMap()
                        .put(
                                105005,
                                new Gson()
                                        .fromJson(
                                                "{\"id\":105005,\"itemType\":\"ITEM_MATERIAL\",\"stackLimit\":9999}",
                                                ItemData.class));
        player = allocate(RecordingPlayer.class);
        player.inventory = allocate(RecordingInventory.class);
        player.inventory.materials = new HashMap<>();
        player.inventory.relics = new HashMap<>();
        player.inventory.grants = new ArrayList<>();
        player.inventory.acceptOutput = true;
        player.state = new ReliquaryState();
        var properties = Player.class.getDeclaredField("properties");
        properties.setAccessible(true);
        properties.set(player, new HashMap<Integer, Integer>());
        player.sent = new ArrayList<>();
        player.setTransmuterState(new ArtifactTransmuterSystem.PlayerState());
    }

    @AfterEach
    void restore() throws Exception {
        configField.set(null, previousConfig);
        if (previousElixir == null) GameData.getItemDataMap().remove(105005);
        else GameData.getItemDataMap().put(105005, previousElixir);
    }

    @Test
    void autoLockUsesItsOwnRequestAndSavesThePlayerProperty() throws Exception {
        var system = new ReliquarySystem(player, 41);
        system.handle(21223, new byte[] {0x28, 1});
        assertEquals(1, player.getProperty(PlayerProperty.PROP_IS_AUTO_UNLOCK_SPECIFIC_EQUIP));
        assertEquals(1, player.saves);
        assertEquals(8244, player.sent.getLast().getOpcode());
        assertArrayEquals(new byte[] {0x30, 1}, player.sent.getLast().getData());

        system.handle(21223, new byte[0]);
        assertEquals(0, player.getProperty(PlayerProperty.PROP_IS_AUTO_UNLOCK_SPECIFIC_EQUIP));
        assertEquals(2, player.saves);
        assertEquals(8244, player.sent.getLast().getOpcode());
        assertArrayEquals(new byte[0], player.sent.getLast().getData());
    }

    @Test
    void autoLockRequiresBothCritSubstatsAndOnlyAppliesToFiveStarGains() throws Exception {
        var affixes = GameData.getReliquaryAffixDataMap();
        var gson = new Gson();
        int critRate = 990001;
        int critDamage = 990002;
        var previousRate = affixes.put(critRate, gson.fromJson(
                "{\"propType\":\"FIGHT_PROP_CRITICAL\"}", ReliquaryAffixData.class));
        var previousDamage = affixes.put(critDamage, gson.fromJson(
                "{\"propType\":\"FIGHT_PROP_CRITICAL_HURT\"}", ReliquaryAffixData.class));
        try {
            var recipient = new Player() {
                @Override public void sendPacket(BasePacket packet) {}
                @Override public void save() {}
            };
            recipient.getReliquaryState().enabledOptions.add(5);
            var inventory = recipient.getInventory();
            var previouslyObtained = lockTestArtifact(5, List.of(critRate, critDamage));
            assertTrue(inventory.addItem(previouslyObtained));
            assertFalse(previouslyObtained.isLocked());

            new ReliquarySystem(recipient, 41).handle(21223, new byte[] {0x28, 1});
            var matching = lockTestArtifact(5, List.of(critRate, critDamage));
            assertTrue(inventory.addItem(matching));
            assertTrue(matching.isLocked());
            assertTrue(matching.toProto().getEquip().getIsLocked());
            assertFalse(previouslyObtained.isLocked());

            var twoRollsOfTheSameStat = lockTestArtifact(5, List.of(critRate, critRate));
            assertTrue(inventory.addItem(twoRollsOfTheSameStat));
            assertFalse(twoRollsOfTheSameStat.isLocked());

            var fourStar = lockTestArtifact(4, List.of(critRate, critDamage));
            assertTrue(inventory.addItem(fourStar));
            assertFalse(fourStar.isLocked());

            var filter = new ReliquaryState.AppendFilter();
            filter.equipType = EquipType.EQUIP_RING.getValue();
            filter.required.add(20);
            filter.optional.add(22);
            filter.minCount = 1;
            var plan = new ReliquaryState.LockScheme();
            plan.append.add(filter);
            var state = recipient.getReliquaryState();
            state.enabledOptions.clear();
            state.schemes.put(15041, List.of(plan));
            assertTrue(ReliquaryAutoLock.matches(matching, state, ReliquaryConfig.get()));
            assertFalse(ReliquaryAutoLock.matches(twoRollsOfTheSameStat, state, ReliquaryConfig.get()));

            state.schemes.clear();
            ReliquaryConfig.get().defaults.put(15041, List.of(plan));
            assertTrue(ReliquaryAutoLock.matches(matching, state, ReliquaryConfig.get()));
            state.disabledSets.add(15041);
            assertFalse(ReliquaryAutoLock.matches(matching, state, ReliquaryConfig.get()));
        } finally {
            if (previousRate == null) affixes.remove(critRate);
            else affixes.put(critRate, previousRate);
            if (previousDamage == null) affixes.remove(critDamage);
            else affixes.put(critDamage, previousDamage);
        }
    }

    private static GameItem lockTestArtifact(int rank, List<Integer> affixes) {
        var item = new GameItem(new Gson().fromJson("""
                {"id":990003,"itemType":"ITEM_RELIQUARY","rankLevel":%d,"equipType":"EQUIP_RING","setId":15041}
                """.formatted(rank), ItemData.class));
        item.getAppendPropIdList().addAll(affixes);
        return item;
    }

    @Test
    void doubleCritRequiresBothMinorAffixesForAutoLockAndQuickLock() throws Exception {
        var mainProps = GameData.getReliquaryMainPropDataMap();
        var affixes = GameData.getReliquaryAffixDataMap();
        var gson = new Gson();
        int mainCritRate = 990004;
        int minorCritRate = 990005;
        int minorCritDamage = 990006;
        var previousMain = mainProps.put(mainCritRate, gson.fromJson(
                "{\"propType\":\"FIGHT_PROP_CRITICAL\"}", ReliquaryMainPropData.class));
        var previousRate = affixes.put(minorCritRate, gson.fromJson(
                "{\"propType\":\"FIGHT_PROP_CRITICAL\"}", ReliquaryAffixData.class));
        var previousDamage = affixes.put(minorCritDamage, gson.fromJson(
                "{\"propType\":\"FIGHT_PROP_CRITICAL_HURT\"}", ReliquaryAffixData.class));
        try {
            var circlet = new GameItem(gson.fromJson("""
                    {"id":990007,"itemType":"ITEM_RELIQUARY","rankLevel":5,"equipType":"EQUIP_DRESS","setId":15041}
                    """, ItemData.class)) {
                @Override public void save() {}
            };
            circlet.setMainPropId(mainCritRate);
            circlet.getAppendPropIdList().add(minorCritDamage);
            player.inventory.relics.put(10L, circlet);

            var doubleCrit = new GameItem(gson.fromJson("""
                    {"id":990008,"itemType":"ITEM_RELIQUARY","rankLevel":5,"equipType":"EQUIP_RING","setId":15041}
                    """, ItemData.class)) {
                @Override public void save() {}
            };
            doubleCrit.getAppendPropIdList().addAll(List.of(minorCritRate, minorCritDamage));
            player.inventory.relics.put(11L, doubleCrit);

            var system = new ReliquarySystem(player, 41);
            player.state.enabledOptions.add(5);
            system.handle(21223, new byte[] {0x28, 1});
            ReliquaryAutoLock.applyOnGain(player, circlet);
            assertFalse(circlet.isLocked());
            ReliquaryAutoLock.applyOnGain(player, doubleCrit);
            assertTrue(doubleCrit.isLocked());
            doubleCrit.setLocked(false);

            var quickLock = SetEquipLockStateBatchReq.newBuilder()
                    .setIsLocked(true).addEquipGuidList(10).addEquipGuidList(11);
            system.handle(PacketOpcodes.SetEquipLockStateBatchReq, quickLock.build().toByteArray());
            assertFalse(circlet.isLocked());
            assertTrue(doubleCrit.isLocked());
            var update = StoreItemChangeNotify.parseFrom(player.sent.get(player.sent.size() - 2).getData());
            assertEquals(StoreItemChangeNotify._ChangeReason._ChangeReason_LOCK_OR_STAR, update.getReason());
            assertFalse(update.getItemList(0).getEquip().getIsLocked());
            assertTrue(update.getItemList(1).getEquip().getIsLocked());

            // Malformed or edited item data must not count the main stat again.
            circlet.getAppendPropIdList().add(minorCritRate);
            assertFalse(ReliquaryAutoLock.matches(circlet, player.state, ReliquaryConfig.get()));

            var config = ReliquaryConfig.get();
            config.options.put(2, new ReliquaryConfig.LockOption("GENERAL_LOCK", EquipType.EQUIP_DRESS, List.of(20)));
            player.state.enabledOptions.add(2);
            system.handle(PacketOpcodes.SetEquipLockStateBatchReq, quickLock.build().toByteArray());
            assertTrue(circlet.isLocked());

            system.handle(PacketOpcodes.SetEquipLockStateBatchReq, quickLock.setIsLocked(false).build().toByteArray());
            assertFalse(circlet.isLocked());
            assertFalse(doubleCrit.isLocked());
        } finally {
            if (previousMain == null) mainProps.remove(mainCritRate);
            else mainProps.put(mainCritRate, previousMain);
            if (previousRate == null) affixes.remove(minorCritRate);
            else affixes.put(minorCritRate, previousRate);
            if (previousDamage == null) affixes.remove(minorCritDamage);
            else affixes.put(minorCritDamage, previousDamage);
        }
    }

    @Test
    void lockOptionWriteAcknowledgesTheChangeAndKeepsTheReadSnapshotSeparate() throws Exception {
        var system = new ReliquarySystem(player, 41);
        var request = SetReliquaryLockGeneralOptionReq.newBuilder().setOptionId(1);
        for (boolean enabled : new boolean[] {true, false}) {
            player.sent.clear();
            system.handle(PacketOpcodes.SetReliquaryLockGeneralOptionReq,
                    request.setIsOpen(enabled).build().toByteArray());

            assertEquals(1, player.sent.size());
            var packet = player.sent.getFirst();
            assertEquals(26750, packet.getOpcode());
            assertEquals(41, PacketHead.parseFrom(packet.getHeader()).getClientSequenceId());
            assertArrayEquals(new byte[0], packet.getData());
            assertEquals(enabled, player.state.enabledOptions.contains(1));

            system.handle(PacketOpcodes.GetReliquaryLockGeneralOptionReq, new byte[0]);
            packet = player.sent.getLast();
            assertEquals(24123, packet.getOpcode());
            assertEquals(enabled ? List.of(1) : List.of(),
                    GetReliquaryLockGeneralOptionRsp.parseFrom(packet.getData()).getEnabledOptionIdListList());
        }
        assertEquals(2, player.saves);

        system.reject(PacketOpcodes.SetReliquaryLockGeneralOptionReq);
        var error = player.sent.getLast();
        assertEquals(26750, error.getOpcode());
        assertNotEquals(0, SetReliquaryLockGeneralOptionRsp.parseFrom(error.getData()).getRetcode());
    }

    @Test
    void defaultSchemeWritePersistsBeforeTheClientRefreshesSettings() throws Exception {
        var sets = GameData.getReliquarySetDataMap();
        var previous = sets.put(15041, new ReliquarySetData());
        try {
            var system = new ReliquarySystem(player, 42);
            player.state.disabledSets.add(15041);
            var request = SetReliquaryDefaultSchemeReq.newBuilder()
                    .setReliquarySetId(15041)
                    .setIsOpen(true)
                    .build();
            system.handle(PacketOpcodes.SetReliquaryDefaultSchemeReq, request.toByteArray());

            assertTrue(player.sent.isEmpty());
            assertEquals(1, player.saves);
            assertTrue(player.state.disabledSets.isEmpty());

            system.handle(PacketOpcodes.GetReliquaryLockGeneralOptionReq, new byte[0]);
            var packet = player.sent.getLast();
            assertEquals(24123, packet.getOpcode());
            assertEquals(0, GetReliquaryLockGeneralOptionRsp.parseFrom(packet.getData())
                    .getDisabledReliquarySetIdListCount());
        } finally {
            if (previous == null) sets.remove(15041);
            else sets.put(15041, previous);
        }
    }

    @Test
    void deleteSchemesRemovesOnlyTheSelectedCustomPlanAndRefreshesTheSet() throws Exception {
        int setId = 15041;
        var sets = GameData.getReliquarySetDataMap();
        var previous = sets.put(setId, new ReliquarySetData());
        var removed = new ReliquaryState.LockScheme();
        removed.schemeId = 1;
        var retained = new ReliquaryState.LockScheme();
        retained.schemeId = 3;
        player.state.schemes.put(setId, new ArrayList<>(List.of(removed, retained)));
        ReliquaryConfig.get().defaults.put(setId, List.of(removed));

        try {
            var system = new ReliquarySystem(player, 43);
            var selection = DeleteReliquarySetSchemeReq.Selection.newBuilder()
                    .setReliquarySetId(setId).setSchemeId(removed.schemeId);
            var invalid = DeleteReliquarySetSchemeReq.newBuilder().addSelectionList(selection)
                    .addSelectionList(selection.clone().setReliquarySetId(0)).build();
            assertThrows(IllegalArgumentException.class,
                    () -> system.handle(20354, invalid.toByteArray()));
            assertEquals(List.of(removed, retained), player.state.schemes.get(setId));
            assertEquals(0, player.saves);

            // Native 20354 request: repeated selection field 4, set ID field 8, plan ID field 15.
            byte[] delete = {0x22, 5, 0x40, (byte) 0xc1, 0x75, 0x78, 1};
            system.handle(20354, delete);
            assertEquals(List.of(retained), player.state.schemes.get(setId));
            assertEquals(1, player.saves);
            assertEquals(25669, player.sent.getFirst().getOpcode());
            assertEquals(43, PacketHead.parseFrom(player.sent.getFirst().getHeader()).getClientSequenceId());
            assertEquals(27096, player.sent.getLast().getOpcode());
            var refresh = GetReliquarySetSchemeRsp.parseFrom(player.sent.getLast().getData());
            var row = refresh.getSetSchemeList(0);
            assertEquals(setId, row.getReliquarySetId());
            assertEquals(1, row.getCustomSchemeListCount());
            assertEquals(3, row.getCustomSchemeList(0).getSchemeId());
            assertEquals(1, row.getDefaultSchemeListCount());

            system.handle(20354, delete);
            assertEquals(1, player.saves);
            assertEquals(27096, player.sent.getLast().getOpcode());
        } finally {
            if (previous == null) sets.remove(setId);
            else sets.put(setId, previous);
        }
    }

    private GetReliquaryOfferingReq.Builder request() {
        return GetReliquaryOfferingReq.newBuilder()
                .setScheduleId(ReliquaryState.Transmuter.SCHEDULE_ID);
    }

    private GetReliquaryOfferingRsp extract(GetReliquaryOfferingReq.Builder request)
            throws Exception {
        new ReliquarySystem(player, 41)
                .handle(PacketOpcodes.GetReliquaryOfferingReq, request.build().toByteArray());
        var packet =
                player.sent.stream().filter(p -> p.getOpcode() == 28301).findFirst().orElseThrow();
        assertNotNull(packet.getHeader());
        return GetReliquaryOfferingRsp.parseFrom(packet.getData());
    }

    private ItemParam material(int count) {
        return ItemParam.newBuilder().setItemId(105002).setCount(count).build();
    }

    @Test
    void transmuterLoginCompletesGuideBeforeSendingOfferData() {
        ArtifactTransmuterSystem.sendLoginNotify(player);
        assertEquals(PacketOpcodes.ServerRedPointStateNotify, player.sent.get(0).getOpcode());
        assertEquals(PacketOpcodes.ReliquaryOfferDataNotify, player.sent.get(1).getOpcode());
    }

    @Test
    void extractionConsumesOnlySubmittedMaterialsAndGrantsTheElixir() throws Exception {
        player.inventory.materials.put(105002, 240);
        var response = extract(request().addItemList(material(100)).addItemList(material(100)));
        assertEquals(0, response.getRetcode());
        assertEquals(40, player.inventory.getItemCountById(105002));
        assertEquals(1, player.inventory.grants.size());
        assertEquals(105005, player.inventory.grants.get(0).getItemId());
        assertEquals(1, player.inventory.grants.get(0).getCount());
        assertEquals(0, player.getTransmuterState().progress);
        assertEquals(1, player.saves);
    }

    @Test
    void fullOutputInventoryDoesNotChargeOrAdvanceProgress() throws Exception {
        player.inventory.materials.put(105002, 200);
        player.inventory.acceptOutput = false;
        assertNotEquals(0, extract(request().addItemList(material(200))).getRetcode());
        assertEquals(200, player.inventory.getItemCountById(105002));
        assertEquals(0, player.getTransmuterState().progress);
        assertEquals(0, player.saves);
    }

    @Test
    void insufficientMaterialsDoNotProduceFreeProgress() throws Exception {
        player.inventory.materials.put(105002, 1);
        assertNotEquals(0, extract(request().addItemList(material(2))).getRetcode());
        assertEquals(1, player.inventory.getItemCountById(105002));
        assertEquals(0, player.getTransmuterState().progress);
        assertTrue(player.inventory.grants.isEmpty());
    }

    @Test
    void emptyRequestDoesNotProduceFreeProgress() throws Exception {
        assertNotEquals(0, extract(request()).getRetcode());
        assertEquals(0, player.getTransmuterState().progress);
        assertEquals(0, player.saves);
    }

    @Test
    void fractionalProgressPersistsWithoutProducingAnItem() throws Exception {
        player.inventory.materials.put(105002, 3);
        assertEquals(0, extract(request().addItemList(material(3))).getRetcode());
        assertEquals(1.5, player.getTransmuterState().progress);
        assertTrue(player.inventory.grants.isEmpty());
        assertEquals(1, player.saves);
    }

    @Test
    void extractionKeepsWorkingAfterMultipleElixirsAndCarriesProgressForward() throws Exception {
        player.inventory.materials.put(105002, 600);
        assertEquals(0, extract(request().addItemList(material(401))).getRetcode());
        assertEquals(2, player.inventory.grants.getFirst().getCount());
        assertEquals(0.5, player.getTransmuterState().progress);

        player.sent.clear();
        assertEquals(0, extract(request().addItemList(material(199))).getRetcode());
        assertEquals(1, player.inventory.grants.getLast().getCount());
        assertEquals(0, player.getTransmuterState().progress);
        assertEquals(0, player.inventory.getItemCountById(105002));
        assertEquals(2, player.saves);
    }

    @Test
    void definitionRepeatsForTheSameSetWithDistinctMaxRolls() throws Exception {
        var config = ReliquaryConfig.get();
        config.constants.put("CONST_VALUE_PURCHASE_RELIQUARY_PARAM", List.of("1"));
        var purchase = new ReliquaryConfig.Purchase();
        purchase.offerSetId = 9999;
        purchase.flowerIds = List.of(98883, 98884);
        purchase.weights = List.of(6600, 3400);
        config.purchases.put(1, purchase);
        var gson = new Gson();
        var pieces = GameData.getItemDataMap();
        var mainProps = GameData.getReliquaryMainPropDataMap();
        var affixes = GameData.getReliquaryAffixDataMap();
        var template = """
                {"id":%d,"itemType":"ITEM_RELIQUARY","equipType":"EQUIP_BRACER","rankLevel":5,
                 "setId":9999,"mainPropDepotId":9999,"appendPropDepotId":9999,"appendPropNum":%d}
                """;
        var threeLinePiece = gson.fromJson(template.formatted(98883, 3), ItemData.class);
        var previousThreeLinePiece = pieces.put(threeLinePiece.getId(), threeLinePiece);
        var piece = gson.fromJson(template.formatted(98884, 4), ItemData.class);
        var previousPiece = pieces.put(piece.getId(), piece);
        var main = gson.fromJson(
                """
                {"id":999900,"propDepotId":9999,"propType":"FIGHT_PROP_HP","weight":1}
                """, ReliquaryMainPropData.class);
        var previousMain = mainProps.put(main.getId(), main);
        var oldAffixes = new HashMap<Integer, ReliquaryAffixData>();
        try {
            for (var prop : List.of(FightProperty.FIGHT_PROP_HP, FightProperty.FIGHT_PROP_CRITICAL,
                    FightProperty.FIGHT_PROP_CRITICAL_HURT, FightProperty.FIGHT_PROP_ELEMENT_MASTERY,
                    FightProperty.FIGHT_PROP_CHARGE_EFFICIENCY)) {
                // The lower tier has a higher ID and selection weight than the top tier.
                for (int tier = 0; tier <= 1; tier++) {
                    int id = 999910 + 2 * prop.getId() + tier;
                    var affix = gson.fromJson(
                            """
                            {"id":%d,"depotId":9999,"propType":"%s","propValue":%d,"weight":%d}
                            """.formatted(id, prop, 2 - tier, 1 + 99 * tier),
                            ReliquaryAffixData.class);
                    oldAffixes.put(id, affixes.put(id, affix));
                }
            }
            player.inventory.materials.put(220109, 1);
            player.inventory.materials.put(105005, 3);
            var request = GetReliquaryPurchaseReq.newBuilder()
                    .setScheduleId(ReliquaryState.Transmuter.SCHEDULE_ID)
                    .setConfigId(1).setReliquaryType(1).setMainPropType(2);
            assertNotEquals(0, define(request.addAllAppendPropTypeList(List.of(20, 20))));
            assertNotEquals(
                    0, define(request.clearAppendPropTypeList().addAllAppendPropTypeList(List.of(2, 20))));
            assertEquals(3, player.inventory.getItemCountById(105005));

            request.clearAppendPropTypeList().addAllAppendPropTypeList(List.of(20, 22));
            for (int i = 0; i < 3; i++) assertEquals(0, define(request));
            assertEquals(0, player.inventory.getItemCountById(105005));
            assertEquals(3, player.inventory.grants.size());
            for (var item : player.inventory.grants) {
                assertEquals(piece.getId(), item.getItemId());
                assertEquals(main.getId(), item.getMainPropId());
                assertEquals(4, item.getAppendPropIdList().size());
                var properties = EnumSet.of(main.getFightProp());
                for (int id : item.getAppendPropIdList()) {
                    var affix = affixes.get(id);
                    assertTrue(properties.add(affix.getFightProp()));
                    assertEquals(2.0f, affix.getPropValue());
                }
                assertEquals(
                        List.of(20, 22),
                        item.getPurchasedAppendPropIdList().stream()
                                .map(id -> affixes.get(id.intValue()).getFightProp().getId())
                                .toList());
                assertEquals(
                        item.getAppendPropIdList().subList(0, 2), item.getPurchasedAppendPropIdList());
                assertEquals(item.getPurchasedAppendPropIdList(), item.getDefiniteAppendPropIdList());
            }

            var legacy = player.inventory.grants.getFirst().copyForGrant();
            legacy.setItemId(threeLinePiece.getId());
            legacy.setItemData(threeLinePiece);
            legacy.getAppendPropIdList().removeLast();
            var oldRolls = List.copyOf(legacy.getAppendPropIdList());
            var oldChosen = List.copyOf(legacy.getPurchasedAppendPropIdList());
            assertTrue(ArtifactTransmuterSystem.repairStartingSubstats(legacy));
            assertEquals(piece.getId(), legacy.getItemId());
            assertEquals(oldRolls, legacy.getAppendPropIdList().subList(0, 3));
            assertEquals(oldChosen, legacy.getPurchasedAppendPropIdList());
            assertEquals(oldChosen, legacy.getDefiniteAppendPropIdList());
            int fourth = legacy.getAppendPropIdList().getLast();
            assertFalse(oldRolls.contains(fourth));
            assertEquals(2.0f, affixes.get(fourth).getPropValue());
            assertFalse(ArtifactTransmuterSystem.repairStartingSubstats(legacy));
        } finally {
            if (previousThreeLinePiece == null) pieces.remove(threeLinePiece.getId());
            else pieces.put(threeLinePiece.getId(), previousThreeLinePiece);
            if (previousPiece == null) pieces.remove(piece.getId());
            else pieces.put(piece.getId(), previousPiece);
            if (previousMain == null) mainProps.remove(main.getId());
            else mainProps.put(main.getId(), previousMain);
            oldAffixes.forEach((id, affix) -> {
                if (affix == null) affixes.remove(id.intValue());
                else affixes.put(id.intValue(), affix);
            });
        }
    }

    private int define(GetReliquaryPurchaseReq.Builder request) throws Exception {
        player.sent.clear();
        new ReliquarySystem(player, 41)
                .handle(PacketOpcodes.GetReliquaryPurchaseReq, request.build().toByteArray());
        var packet = player.sent.stream().filter(p -> p.getOpcode() == PacketOpcodes.ReliquaryOfferDefineRsp)
                .findFirst().orElseThrow();
        return GetReliquaryPurchaseRsp.parseFrom(packet.getData()).getRetcode();
    }

    @Test
    void duplicateOrLockedRelicsAreRejectedBeforeAnyConsumption() throws Exception {
        var relic = new GameItem();
        relic.setItemData(
                new Gson()
                        .fromJson(
                                "{\"id\":75554,\"itemType\":\"ITEM_RELIQUARY\",\"rankLevel\":5}",
                                ItemData.class));
        relic.setLevel(21);
        player.inventory.relics.put(99L, relic);
        assertNotEquals(
                0,
                extract(request().addReliquaryGuidList(99).addReliquaryGuidList(99)).getRetcode());
        assertSame(relic, player.inventory.getItemByGuid(99));
        player.sent.clear();
        relic.setLocked(true);
        assertNotEquals(0, extract(request().addReliquaryGuidList(99)).getRetcode());
        assertSame(relic, player.inventory.getItemByGuid(99));
        assertEquals(0, player.saves);
    }

    @Test
    void staleScheduleDoesNotChargeMaterials() throws Exception {
        player.inventory.materials.put(105002, 200);
        assertNotEquals(
                0, extract(request().setScheduleId(700).addItemList(material(200))).getRetcode());
        assertEquals(200, player.inventory.getItemCountById(105002));
    }

    @Test
    void filterSnapshotRestoresMultipleSetsUnderTheSameKey() throws Exception {
        var data =
                ReliquaryFilterStateSaveNotify.newBuilder()
                        .addReliquaryFilterStateMap(
                                Uint32Pair.newBuilder().setKey(3).setValue(15001))
                        .addReliquaryFilterStateMap(
                                Uint32Pair.newBuilder().setKey(3).setValue(15002))
                        .build();
        new ReliquarySystem(player, 0).handle(842, data.toByteArray());
        assertEquals(1, player.saves);
        var gson = new Gson();
        player.state = gson.fromJson(gson.toJson(player.state), ReliquaryState.class);
        player.sent.clear();
        new ReliquarySystem(player, 0).sendFilter();
        assertEquals(6229, player.sent.get(0).getOpcode());
        assertEquals(
                data.getReliquaryFilterStateMapList(),
                ReliquaryFilterStateNotify.parseFrom(player.sent.get(0).getData())
                        .getReliquaryFilterStateMapList());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void fourLineArtifactCanReshapeAnyPairAtPlusTwenty(boolean elixirDefined) throws Exception {
        ReliquaryConfig.get().constants.put("CONST_VALUE_RELIQUARY_DUST_PARAM_1",
                List.of("2", "21;5;3", "105006", "1,1", "1,1", "1,2"));
        ReliquaryConfig.get().constants.put("CONST_VALUE_RELIQUARY_DUST_PARAM_2", List.of("6,2"));
        var gson = new Gson();
        var definition = gson.fromJson("""
                {"id":75553,"itemType":"ITEM_RELIQUARY","equipType":"EQUIP_BRACER","rankLevel":5,
                 "appendPropNum":3,"appendPropDepotId":501,"mainPropDepotId":4000,
                 "maxLevel":21,"addPropLevels":[5,9,13,17,21]}
                """, ItemData.class);
        var relic = new GameItem(definition) {
            @Override
            public void save() {}
        };
        long guid = 99L;
        var guidField = GameItem.class.getDeclaredField("guid");
        guidField.setAccessible(true);
        guidField.setLong(relic, guid);
        player.inventory.relics.put(guid, relic);
        player.inventory.materials.put(105006, 1);
        var rolls = List.of(9901, 9902, 9903, 9904, 9904, 9904, 9904, 9904, 9904);
        relic.getAppendPropIdList().addAll(rolls);
        var originalChoices = List.of(9903, 9904);
        if (elixirDefined) relic.markAsDefinedReliquary(originalChoices);
        var props = List.of("CRITICAL", "CRITICAL_HURT", "ATTACK_PERCENT", "CHARGE_EFFICIENCY");
        var affixes = GameData.getReliquaryAffixDataMap();
        var previous = new HashMap<Integer, ReliquaryAffixData>();
        try {
            for (int i = 0; i < props.size(); i++) {
                int id = rolls.get(i);
                previous.put(id, affixes.put(id, gson.fromJson("""
                        {"id":%d,"depotId":501,"propType":"FIGHT_PROP_%s","propValue":0.05,
                         "weight":100,"upgradeWeight":100}
                        """.formatted(id, props.get(i)), ReliquaryAffixData.class)));
            }
            var system = new ReliquarySystem(player, 41);
            var request = GetReliquaryDustReq.newBuilder().setGuid(guid)
                    .addAppendPropTypeList(20).addAppendPropTypeList(22).build();
            relic.setLevel(20);
            assertThrows(IllegalArgumentException.class, () -> system.handle(
                    PacketOpcodes.GetReliquaryDustReq, request.toByteArray()));
            assertEquals(1, player.inventory.getItemCountById(105006));

            relic.setLevel(21);
            int selectedRolls = 0;
            int rollsSampled = 0;
            var chosenStats = request.getAppendPropTypeListList();
            for (int i = 0; i < 2_000; i++) {
                var result = ReliquaryDustSystem.reshuffleNative(relic, chosenStats, 0);
                assertNotNull(result);
                for (int id : result.subList(4, result.size())) {
                    if (chosenStats.contains(affixes.get(id).getFightProp().getId())) selectedRolls++;
                    rollsSampled++;
                }
            }
            double selectedShare = (double) selectedRolls / rollsSampled;
            assertEquals(7.0 / 12.0, selectedShare, 0.03);

            system.handle(PacketOpcodes.GetReliquaryDustReq, request.toByteArray());
            var snapshot = ReliquaryReforgeDataNotify.parseFrom(player.sent.getFirst().getData());
            var candidate = snapshot.getReforgeRecordList(0).getAppendPropIdListList();
            assertEquals(chosenStats, snapshot.getReforgeRecordList(0).getAppendPropTypeListList());
            assertEquals(rolls.size(), candidate.size());
            assertEquals(rolls, relic.getAppendPropIdList());
            assertEquals(0, player.inventory.getItemCountById(105006));
            var confirm = GetReliquaryDustSelectReq.newBuilder().setGuid(guid).setIsUseNew(true).build();
            system.handle(PacketOpcodes.GetReliquaryDustSelectReq, confirm.toByteArray());
            assertEquals(candidate, relic.getAppendPropIdList());
            if (elixirDefined) assertEquals(originalChoices, relic.getPurchasedAppendPropIdList());
            assertNull(player.state.pending);
        } finally {
            previous.forEach((id, affix) -> {
                if (affix == null) affixes.remove(id.intValue());
                else affixes.put(id.intValue(), affix);
            });
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }

    private static final class RecordingPlayer extends Player {
        RecordingInventory inventory;
        ReliquaryState state;
        List<BasePacket> sent;
        int saves;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public ReliquaryState getReliquaryState() {
            return state;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            sent.add(packet);
        }

        @Override
        public void save() {
            saves++;
        }
    }

    private static final class RecordingInventory extends Inventory {
        Map<Integer, Integer> materials;
        Map<Long, GameItem> relics;
        List<GameItem> grants;
        boolean acceptOutput;

        private RecordingInventory() {
            super(null);
        }

        @Override
        public GameItem getItemByGuid(long guid) {
            return relics.get(guid);
        }

        @Override
        public Long2ObjectMap<GameItem> getItems() {
            return new Long2ObjectOpenHashMap<>(relics);
        }

        @Override
        public int getItemCountById(int id) {
            return materials.getOrDefault(id, 0);
        }

        @Override
        public synchronized boolean payItems(Iterable<ItemParamData> items) {
            for (var item : items)
                if (getItemCountById(item.getId()) < item.getCount()) return false;
            for (var item : items) materials.merge(item.getId(), -item.getCount(), Integer::sum);
            return true;
        }

        @Override
        public synchronized boolean removeItem(GameItem item) {
            return relics.values().remove(item);
        }

        @Override
        public synchronized InventoryAddResult addItems(
                Collection<GameItem> items,
                ActionReason reason,
                InventoryAddPolicy policy,
                BooleanSupplier authorize,
                Runnable confirmed) {
            if (!acceptOutput)
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            if (!authorize.getAsBoolean())
                return InventoryAddResult.rejected(
                        items, InventoryAddResult.Status.AUTHORIZATION_FAILED);
            grants.addAll(items);
            confirmed.run();
            return new InventoryAddResult(
                    items.stream()
                            .map(
                                    item ->
                                            new InventoryAddResult.Entry(
                                                    item.getItemId(),
                                                    item.getCount(),
                                                    item.getCount(),
                                                    InventoryAddResult.Status.ADDED))
                            .toList());
        }
    }
}
