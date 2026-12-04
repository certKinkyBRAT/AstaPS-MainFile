package emu.grasscutter.game.managers.blossom;

import static org.junit.jupiter.api.Assertions.*;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.managers.blossom.BlossomGraph.*;
import emu.grasscutter.game.managers.blossom.BlossomManager.*;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.net.proto.ResinCostTypeOuterClass.ResinCostType;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.SceneGadget;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.scripts.data.SceneSuite;
import emu.grasscutter.scripts.data.SceneTrigger;
import emu.grasscutter.scripts.serializer.LuaSerializer;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.luaj.vm2.*;

@ExtendWith(ServerResourceFixture.class)
class BlossomNativeEncounterTest {
    private static BlossomActivity encounter() {
        var graph = new CityGraph(1, List.of(), Set.of(1, 3));
        var camp = new CampNode(101001001, graph);
        camp.blossom = new Blossom(Blossom.Type.REVELATION, 0);
        return new BlossomActivity(null, camp);
    }

    private static SceneGadget reward(boolean enabled) {
        var lua = new LuaTable();
        lua.set("config_id", LuaValue.valueOf(1006));
        lua.set("is_blossom_chest", LuaValue.valueOf(enabled));
        return new LuaSerializer().toObject(SceneGadget.class, lua);
    }

    @Test
    void nativeLuaCompletionMakesRewardClaimable() {
        var activity = encounter();
        assertEquals(1, activity.scheduleState());
        activity.beginNative(2);
        assertEquals(2, activity.scheduleState());
        assertFalse(activity.addNativeProgress());
        assertTrue(activity.addNativeProgress());
        assertFalse(activity.addNativeProgress());
        var marker = reward(true);
        assertTrue(marker.is_blossom_chest);
        assertTrue(activity.completeFromLua(marker));
        assertEquals(3, activity.scheduleState());
        assertTrue(activity.rewardReady());
        assertFalse(activity.completeFromLua(marker));
    }

    @Test
    void unmarkedLuaGadgetCannotCompleteEncounter() {
        var activity = encounter();
        activity.beginNative(1);
        assertTrue(activity.addNativeProgress());
        assertFalse(activity.completeFromLua(reward(false)));
        assertEquals(2, activity.scheduleState());
        assertFalse(activity.rewardReady());
    }

    @Test
    void importedCampKeepsItsRosterOutOfTheInitialSuite() throws Exception {
        ScriptLoader.init();
        var bindings = ScriptLoader.getEngine().createBindings();
        ScriptLoader.evalSource("imported camp fixture", """
                monsters = {}
                for i = 1, 9 do monsters[i] = { config_id = i, monster_id = 25503201 } end
                gadgets = { { config_id = 343007, gadget_id = 70360056,
                              pos = {x = 1, y = 2, z = 3}, rot = {x = 0, y = 0, z = 0} } }
                """, bindings);
        ImportedBlossomEncounter.complete(3, 133520343, bindings);
        var serializer = ScriptLoader.getSerializer();
        var suites = serializer.toList(SceneSuite.class, bindings.get("suites"));
        assertEquals(List.of(343007), suites.getFirst().gadgets);
        assertTrue(suites.getFirst().monsters.isEmpty());
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9), suites.get(1).monsters);
        var triggers = serializer.toList(SceneTrigger.class, bindings.get("triggers"));
        assertEquals(List.of(EventType.EVENT_SELECT_OPTION, EventType.EVENT_ANY_MONSTER_DIE,
                EventType.EVENT_BLOSSOM_PROGRESS_FINISH),
                triggers.stream().map(SceneTrigger::getEvent).toList());
        var gadgets = serializer.toList(SceneGadget.class, bindings.get("gadgets"));
        assertEquals(343009, gadgets.get(1).config_id);
        assertTrue(gadgets.get(1).is_blossom_chest);
    }

    @Test
    void flowerInteractionRequiresAConfirmedPaymentChoice() {
        var request = GadgetInteractReq.newBuilder().setGadgetEntityId(10);
        assertFalse(BlossomManager.isClaimFinish(request.build()));
        request.setResinCostType(ResinCostType.ResinCostType_FRAGILE);
        assertFalse(BlossomManager.isClaimFinish(
                request.setOpType(InterOpType.InterOpType_INTER_OP_START).build()));
        assertTrue(BlossomManager.isClaimFinish(
                request.setOpType(InterOpType.InterOpType_INTER_OP_FINISH).build()));
        assertTrue(BlossomManager.isClaimFinish(request.setResinCostType(
                ResinCostType.ResinCostType_HCOIN).build()));
        assertEquals(new ClaimCost(3, 107009, 1),
                BlossomManager.claimCost(ResinCostType.ResinCostType_MATERIAL, 0, 1));
        assertEquals(new ClaimCost(3, 201, 50),
                BlossomManager.claimCost(ResinCostType.ResinCostType_HCOIN, 0, 1));
    }

    @Test
    void missingSnezhnayaScriptLoadsBothFlowerTypesAndTwoAuthoredWaveRosters() throws Exception {
        ScriptLoader.init();
        var group = SceneGroup.of(133708036).load(3);
        assertTrue(BlossomManager.hasEncounter(group));
        assertEquals(List.of(36007, 36008), group.getSuiteByIndex(1).gadgets);
        assertTrue(group.getSuiteByIndex(1).monsters.isEmpty());
        assertEquals(List.of(25131001, 25131401, 25131601),
                group.getSuiteByIndex(2).sceneMonsters.stream().map(m -> m.monster_id).toList());
        assertEquals(List.of(25131201, 25131201, 25131601),
                group.getSuiteByIndex(3).sceneMonsters.stream().map(m -> m.monster_id).toList());
        assertTrue(group.gadgets.get(36009).is_blossom_chest);
        assertEquals(7683.596, group.gadgets.get(36007).pos.getX(), 0.001);
    }

    @Test
    void bothFontaineRoutesHavePlayableFirstSuccessors() throws Exception {
        ScriptLoader.init();
        for (int groupId : List.of(133403313, 133412177)) {
            var group = SceneGroup.of(groupId).load(3);
            assertTrue(BlossomManager.hasEncounter(group));
            assertEquals(List.of(70360056, 70360057), group.getSuiteByIndex(1).sceneGadgets.stream()
                    .map(gadget -> gadget.gadget_id).toList());
            assertEquals(2, group.getSuiteByIndex(2).sceneMonsters.size());
            assertEquals(2, group.getSuiteByIndex(3).sceneMonsters.size());
        }
    }

    @Test
    void erinnyesSuccessorsUseTheSurfaceRouteForOutcropsRewardsAndWaves() throws Exception {
        ScriptLoader.init();
        var camps = List.of(
                new Position(3612.2007f, 483.12573f, 3011.7634f),
                new Position(3607.154f, 499.915f, 3077.438f),
                new Position(3667.607f, 502.90576f, 3088.6006f));
        for (int i = 0; i < camps.size(); i++) {
            var group = SceneGroup.of(133412177 + i).load(3);
            var anchor = camps.get(i);
            int configBase = (177 + i) * 1000;
            assertEquals(0, group.gadgets.get(configBase + 7).pos.computeDistance(anchor), 0.0001);
            assertEquals(0, group.gadgets.get(configBase + 8).pos.computeDistance(anchor), 0.0001);
            var reward = group.gadgets.get(configBase + 9);
            assertTrue(reward.is_blossom_chest);
            assertEquals(0, reward.pos.computeDistance(anchor), 0.0001);
            var firstWave = group.getSuiteByIndex(2).sceneMonsters;
            assertEquals(i == 1 ? 5 : 2, firstWave.size());
            assertEquals(2, group.getSuiteByIndex(3).sceneMonsters.size());
            assertTrue(group.monsters.values().stream().allMatch(monster ->
                    monster.pos.computeDistance(anchor) <= 6 && Math.abs(monster.pos.getY() - anchor.getY()) <= 2.25));
        }
    }
}
