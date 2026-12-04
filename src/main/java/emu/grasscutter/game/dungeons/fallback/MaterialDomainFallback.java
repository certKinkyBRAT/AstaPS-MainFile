package emu.grasscutter.game.dungeons.fallback;

import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.enums.DungeonSubType;
import emu.grasscutter.game.world.Position;
import java.util.Map;

/** Encounters for daily material domains whose combat scripts are missing or placeholders. */
final class MaterialDomainFallback {
    private static final int REWARD_STATUE = 70340014;
    private static final int FIRE_REWARD_STATUE = 70340012;

    private static final Encounter LIGHTLESS_CAPITAL = encounter(
            wave(23070101, 23070101, 23074101, 23074101),
            wave(23074101, 23074101, 23079101));
    private static final Encounter LOST_MOONCOURT = encounter(
            wave(23070101, 23070101, 23076101, 23076101),
            wave(23079301, 23076101, 23076101));

    private static final Map<Integer, Encounter> ENCOUNTERS = Map.ofEntries(
            // Pale Forgotten Glory
            Map.entry(40760, encounter(wave(22110202, 22110202), wave(22110102))),
            Map.entry(40761, encounter(wave(22110403, 22110403, 22110403), wave(22110302))),
            Map.entry(40762, encounter(wave(22110102, 22110102))),
            Map.entry(40763, encounter(wave(22110302, 22110302))),
            // Echoes of the Deep Tides (Pneuma meka).
            Map.entry(40770, encounter(wave(25010201, 24065101, 25010201),
                    wave(24065101, 25010401, 24065101))),
            Map.entry(40771, encounter(wave(25010201, 24065401, 24065401, 25010201),
                    wave(25010401, 24066201, 25010401))),
            Map.entry(40772, encounter(wave(24065101, 23020101, 24065101),
                    wave(23030101, 24065801))),
            Map.entry(40773, encounter(wave(25010401, 24065801, 25010401),
                    wave(23020101, 24066001))),
            // Blazing Ruins
            Map.entry(40764, encounter(wave(26200101, 26200101, 26200101, 26200101),
                    wave(26200101, 26200201, 26200101))),
            Map.entry(40765, encounter(wave(25501101, 25504101, 25504101, 25501101),
                    wave(25505101, 25510101, 25505101))),
            Map.entry(40766, encounter(wave(26200101, 25501101, 26200101),
                    wave(26200201, 25510201, 26200201))),
            Map.entry(40767, encounter(wave(26270101, 26270101))),
            // Ancient Watchtower
            Map.entry(40774, encounter(wave(26220101, 26220101, 26220101, 26220101),
                    wave(26220101, 26220201, 26220101))),
            Map.entry(40775, encounter(wave(25501201, 25503101, 25503101, 25501201),
                    wave(25502101, 25510301, 25502101))),
            Map.entry(40776, encounter(wave(26220101, 25501201, 26220101),
                    wave(26220201, 25510401, 26220201))),
            Map.entry(40777, encounter(wave(24090101))),
            // Lightless Capital and Lost Mooncourt
            Map.entry(40704, LIGHTLESS_CAPITAL),
            Map.entry(40705, LIGHTLESS_CAPITAL),
            Map.entry(40706, LIGHTLESS_CAPITAL),
            Map.entry(40707, encounter(wave(23079201, 23085301, 23079201))),
            Map.entry(40816, LOST_MOONCOURT),
            Map.entry(40817, LOST_MOONCOURT),
            Map.entry(40818, LOST_MOONCOURT),
            Map.entry(40819, encounter(wave(23085101, 23085101))),
            // Scars of Cursed Obsession
            Map.entry(40832, encounter(wave(25131501, 25131701, 25131501),
                    wave(25131101, 25131101))),
            Map.entry(40833, encounter(wave(25131501, 25131701, 25131501),
                    wave(25131201, 25131201))),
            Map.entry(40834, encounter(wave(25132601, 25132701), wave(25133701, 25132801))),
            Map.entry(40835, encounter(wave(25133601, 25133701))),
            // Relics of the Fallen Grace
            Map.entry(40836, encounter(wave(25131401, 25131601, 25131401),
                    wave(25131601, 25131001, 25131601))),
            Map.entry(40837, encounter(wave(25130201, 25130301, 25130201),
                    wave(25130101, 25130101))),
            Map.entry(40838, new Encounter(true, new int[][] {
                    wave(25138001, 25138001, 25138001), wave(25138001, 25138001, 25138001),
                    wave(25138001, 25138001, 25138001)
            })),
            Map.entry(40839, new Encounter(true, new int[][] {
                    wave(25138001, 25137001, 25138001), wave(25138001, 25137001, 25138001)
            })));

    private MaterialDomainFallback() {}

    static Encounter encounterFor(DungeonData data) {
        var type = data.getSubType();
        if (type != DungeonSubType.DUNGEON_SUB_TALENT && type != DungeonSubType.DUNGEON_SUB_WEAPON) {
            return null;
        }
        return ENCOUNTERS.get(data.getSceneId());
    }

    static Position keyPosition(int sceneId, Position entrance) {
        int arena = DomainDungeonHelper.resolveClientSceneId(sceneId);
        if (arena >= 40764 && arena <= 40767 || arena >= 40774 && arena <= 40777) {
            return new Position(500, entrance.getY(), 500);
        }
        if (arena >= 40754 && arena <= 40757) {
            return new Position(-0.044f, 8.821f, 0.041f);
        }
        return new Position(0, entrance.getY(), 0);
    }

    static Position rewardPosition(int sceneId) {
        int arena = DomainDungeonHelper.resolveClientSceneId(sceneId);
        if (arena >= 40764 && arena <= 40767) {
            // Same corridor and rear platform as the Derelict Masonry Dock.
            return ArtifactDomainFallback.rewardPosition(arena + 32);
        }
        if (arena >= 40770 && arena <= 40773) {
            return new Position(0.016f, -0.438f, -40.416f);
        }
        if (arena >= 40774 && arena <= 40777) {
            return new Position(499.84f, 69.85f, 456.45f);
        }
        if (arena >= 40760 && arena <= 40763) {
            return new Position(0, 8.780f, -46.85f);
        }
        return ArtifactDomainFallback.rewardPosition(arena);
    }

    static int rewardStatueId(int sceneId) {
        int arena = DomainDungeonHelper.resolveClientSceneId(sceneId);
        return arena >= 40770 && arena <= 40777 ? FIRE_REWARD_STATUE : REWARD_STATUE;
    }

    static int volkodlakElement(int sceneId, int monsterId) {
        // GV_Vulkodlak_ElementType is an ability selector, not the ElementType enum.
        return switch (sceneId) {
            case 40832, 40833 -> switch (monsterId) {
                case 25131501 -> 1; // Dendro raider
                case 25131701 -> 0; // Anemo sharpshooter
                case 25131101 -> 5; // Geo lobber
                case 25131201 -> 2; // Cryo basher
                default -> -1;
            };
            case 40836 -> switch (monsterId) {
                case 25131401 -> 3; // Pyro raider
                case 25131601 -> 2; // Cryo sharpshooter
                case 25131001 -> 1; // Dendro lobber
                default -> -1;
            };
            default -> -1;
        };
    }

    private static int[] wave(int... monsterIds) {
        return monsterIds;
    }

    private static Encounter encounter(int[]... waves) {
        return new Encounter(false, waves);
    }

    record Encounter(boolean replaceEachKill, int[][] monsters) {
        int[][] spawnConfigIds() {
            int nextId = 1001;
            int[][] configs = new int[monsters.length][];
            for (int wave = 0; wave < monsters.length; wave++) {
                configs[wave] = new int[monsters[wave].length];
                for (int slot = 0; slot < configs[wave].length; slot++) {
                    configs[wave][slot] = nextId++;
                }
            }
            return configs;
        }
    }
}
