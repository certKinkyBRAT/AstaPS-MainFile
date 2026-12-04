package emu.grasscutter.game.managers.blossom;

import emu.grasscutter.scripts.ScriptLoader;
import java.util.Map;
import javax.script.Bindings;
import javax.script.ScriptException;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

/** Restores the encounter lifecycle for incomplete imported groups. */
public final class ImportedBlossomEncounter {
    private record Camp(int worktop, int reward, int monsterCount) {}

    // Config IDs and counts are corroborated by the 7.2 LevelDesign and BlossomGroups data.
    private static final Map<Integer, Camp> CAMPS = Map.of(
            133520343, new Camp(343007, 343009, 9),
            133601147, new Camp(147008, 147009, 8));

    private ImportedBlossomEncounter() {}

    public static boolean hasStandaloneCamp(int sceneId, int groupId) {
        return sceneId == 3 && RecoveredBlossomCamps.hasAnchor(groupId);
    }

    public static void complete(int sceneId, int groupId, Bindings bindings) throws ScriptException {
        if (sceneId != 3) return;
        var camp = CAMPS.get(groupId);
        var recovered = RecoveredBlossomCamps.get(groupId);
        if (camp == null && recovered == null) return;
        var triggers = bindings.get("triggers");
        if (triggers instanceof LuaTable table && table.length() > 0) return;
        if (recovered != null) {
            bindings.put("blossomRecovery", recovered.toLua());
            camp = new Camp(recovered.reward() - 1, recovered.reward(), recovered.monsterCount());
        }
        bindings.put("blossomGroupId", LuaValue.valueOf(groupId));
        bindings.put("blossomWorktopId", LuaValue.valueOf(camp.worktop()));
        bindings.put("blossomRewardId", LuaValue.valueOf(camp.reward()));
        bindings.put("blossomMonsterCount", LuaValue.valueOf(camp.monsterCount()));
        ScriptLoader.evalSource("ImportedBlossomEncounter", """
                local worktop, reward, anchor
                local worktops = {}
                for _, gadget in ipairs(gadgets or {}) do
                    if gadget.gadget_id == 70360056 or gadget.gadget_id == 70360057 then
                        anchor = gadget
                        table.insert(worktops, gadget.config_id)
                    end
                    if gadget.config_id == blossomWorktopId then worktop = gadget end
                    if gadget.config_id == blossomRewardId then reward = gadget end
                end
                local waves = {}
                if blossomRecovery then
                    local recovery = blossomRecovery
                    anchor = anchor or recovery.anchor
                    if not anchor then return end
                    monsters, gadgets, worktops = {}, {}, {}
                    local configIndex = 0
                    for waveIndex, enemies in ipairs(recovery.waves) do
                        waves[waveIndex] = {}
                        for i, monsterId in ipairs(enemies) do
                            configIndex = configIndex + 1
                            local configId = recovery.configs[configIndex]
                            local angle = 2 * math.pi * (i - 1) / #enemies
                            local pos = recovery.spawnPoints and recovery.spawnPoints[i]
                                or { x = anchor.pos.x + 5 * math.cos(angle),
                                     y = anchor.pos.y + 0.2,
                                     z = anchor.pos.z + 5 * math.sin(angle) }
                            table.insert(monsters, { config_id = configId, monster_id = monsterId,
                                pos = pos, rot = {x = 0, y = 270 - angle * 180 / math.pi, z = 0},
                                level = 36 })
                            table.insert(waves[waveIndex], configId)
                        end
                    end
                    for i, kind in ipairs({70360056, 70360057}) do
                        local configId = blossomRewardId - 3 + i
                        table.insert(gadgets, { config_id = configId, gadget_id = kind,
                            pos = anchor.pos, rot = anchor.rot, area_id = anchor.area_id, state = 0 })
                        table.insert(worktops, configId)
                    end
                    worktop = anchor
                else
                    if not monsters or #monsters ~= blossomMonsterCount then return end
                    waves[1] = {}
                    for _, monster in ipairs(monsters) do table.insert(waves[1], monster.config_id) end
                end
                if not worktop then return end
                if not reward then
                    reward = { config_id = blossomRewardId, gadget_id = 70210106,
                               pos = worktop.pos, rot = worktop.rot }
                    table.insert(gadgets, reward)
                end
                reward.is_blossom_chest = true

                local waveIndex, remaining, killed = 0, 0, {}
                local function startWave(context, nextWave)
                    local result = ScriptLib.AddExtraGroupSuite(context, blossomGroupId, nextWave + 1)
                    if result == 0 then
                        waveIndex, remaining, killed = nextWave, #waves[nextWave], {}
                    end
                    return result
                end

                function imported_blossom_selected(context, evt)
                    if evt.param2 ~= 187 then return false end
                    for _, configId in ipairs(worktops) do
                        if evt.param1 == configId then return true end
                    end
                    return false
                end

                function imported_blossom_select(context, evt)
                    return startWave(context, 1)
                end

                function imported_blossom_death(context, evt)
                    if waveIndex == 0 or killed[evt.param1] then return 0 end
                    for _, configId in ipairs(waves[waveIndex]) do
                        if evt.param1 == configId then
                            killed[configId] = true
                            remaining = remaining - 1
                            local result = ScriptLib.AddBlossomScheduleProgressByGroupId(context, blossomGroupId)
                            if result == 0 and remaining == 0 and waveIndex < #waves then
                                return startWave(context, waveIndex + 1)
                            end
                            return result
                        end
                    end
                    return 0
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
                init_config = { suite = 1, end_suite = 0, rand_suite = false }
                suites = {
                    { gadgets = worktops, monsters = {}, regions = {},
                      triggers = {"blossom_select", "blossom_death", "blossom_finish"}, rand_weight = 100 }
                }
                for _, wave in ipairs(waves) do
                    table.insert(suites, { gadgets = {}, monsters = wave, regions = {},
                                          triggers = {}, rand_weight = 0 })
                end
                """, bindings);
    }
}
