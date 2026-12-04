package emu.grasscutter.game.managers.blossom;

import emu.grasscutter.scripts.ScriptLoader;
import java.util.Map;
import javax.script.Bindings;
import javax.script.ScriptException;
import org.luaj.vm2.LuaValue;

/** Restores the encounter lifecycle for imported groups with a complete monster roster. */
public final class ImportedBlossomEncounter {
    private record Camp(int worktop, int reward, int monsterCount) {}

    // Config IDs and counts are corroborated by the 7.2 LevelDesign and BlossomGroups data.
    private static final Map<Integer, Camp> CAMPS = Map.of(
            133520343, new Camp(343007, 343009, 9),
            133601147, new Camp(147008, 147009, 8));

    private ImportedBlossomEncounter() {}

    public static void complete(int groupId, Bindings bindings) throws ScriptException {
        var camp = CAMPS.get(groupId);
        if (camp == null) return;
        bindings.put("blossomGroupId", LuaValue.valueOf(groupId));
        bindings.put("blossomWorktopId", LuaValue.valueOf(camp.worktop()));
        bindings.put("blossomRewardId", LuaValue.valueOf(camp.reward()));
        bindings.put("blossomMonsterCount", LuaValue.valueOf(camp.monsterCount()));
        ScriptLoader.evalSource("ImportedBlossomEncounter", """
                if not monsters or #monsters ~= blossomMonsterCount or
                        (triggers and next(triggers) ~= nil) then return end
                local worktop, reward
                for _, gadget in ipairs(gadgets or {}) do
                    if gadget.config_id == blossomWorktopId then worktop = gadget end
                    if gadget.config_id == blossomRewardId then reward = gadget end
                end
                if not worktop then return end
                if not reward then
                    reward = { config_id = blossomRewardId, gadget_id = 70210106,
                               pos = worktop.pos, rot = worktop.rot }
                    table.insert(gadgets, reward)
                end
                reward.is_blossom_chest = true

                function imported_blossom_selected(context, evt)
                    return evt.param1 == blossomWorktopId and evt.param2 == 187
                end

                function imported_blossom_select(context, evt)
                    return ScriptLib.AddExtraGroupSuite(context, blossomGroupId, 2)
                end

                function imported_blossom_death(context, evt)
                    return ScriptLib.AddBlossomScheduleProgressByGroupId(context, blossomGroupId)
                end

                function imported_blossom_finish(context, evt)
                    return ScriptLib.CreateBlossomChestByGroupId(context, blossomGroupId, blossomRewardId)
                end

                triggers = {
                    { name = "blossom_select", event = EventType.EVENT_SELECT_OPTION,
                      source = "", condition = "imported_blossom_selected",
                      action = "imported_blossom_select", trigger_count = 0 },
                    { name = "blossom_death", event = EventType.EVENT_ANY_MONSTER_DIE,
                      source = "", condition = "", action = "imported_blossom_death", trigger_count = 0 },
                    { name = "blossom_finish", event = EventType.EVENT_BLOSSOM_PROGRESS_FINISH,
                      source = "", condition = "", action = "imported_blossom_finish", trigger_count = 0 }
                }
                local roster = {}
                for _, monster in ipairs(monsters) do table.insert(roster, monster.config_id) end
                suites = {
                    { gadgets = {blossomWorktopId}, monsters = {}, regions = {},
                      triggers = {"blossom_select", "blossom_death", "blossom_finish"}, rand_weight = 100 },
                    { gadgets = {}, monsters = roster, regions = {}, triggers = {}, rand_weight = 0 }
                }
                """, bindings);
    }
}
