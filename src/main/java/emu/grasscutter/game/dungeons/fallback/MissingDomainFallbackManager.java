package emu.grasscutter.game.dungeons.fallback;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.DungeonManager;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger;
import emu.grasscutter.game.dungeons.challenge.trigger.KillMonsterCountTrigger;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.data.SceneGadget;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.scripts.data.SceneMonster;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import emu.grasscutter.server.packet.send.PacketWorktopOptionNotify;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MissingDomainFallbackManager {
    private static final int LOCAL_CHALLENGE_ID = 1;

    // Standard "Defeat X opponent(s) within Y seconds" challenge config.
    // Do not confuse this with DungeonPass condition id 51.
    private static final int CHALLENGE_DATA_ID = 2;

    // Standard worktop option used by domain challenge starter keys.
    private static final int START_OPTION_ID = 7;

    // Shared fallback starter key config id used in the resource group scripts.
    private static final int STARTER_KEY_CONFIG_ID = 9001;

    private static final Map<Integer, FallbackDomainConfig> CONFIGS_BY_SCENE = Map.ofEntries(

			// Sanctum of Rainbow Spirits / The Burning Gauntlet I
			Map.entry(
					40792,
					FallbackDomainConfig.exactDungeonIds(
							40792,
							Set.of(5018),
							240792001,
							240792004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004},
									{1005, 1006, 1007}
							})),
			
			// Sanctum of Rainbow Spirits / The Burning Gauntlet II
			Map.entry(
					40793,
					FallbackDomainConfig.exactDungeonIds(
							40793,
							Set.of(5019),
							240793001,
							240793004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004},
									{1005, 1006, 1007}
							})),

			// Sanctum of Rainbow Spirits / The Burning Gauntlet III
			Map.entry(
					40794,
					FallbackDomainConfig.exactDungeonIds(
							40794,
							Set.of(5020),
							240794001,
							240794004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003},
									{1004, 1005, 1006}
							})),

			// Sanctum of Rainbow Spirits / The Burning Gauntlet IV
			Map.entry(
					40795,
					FallbackDomainConfig.exactDungeonIds(
							40795,
							Set.of(5021),
							240795001,
							240795004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003}
							})),
			
            // Derelict Masonry Dock / Domain of Blessing: Deepfire Construct I
            Map.entry(
                    40796,
                    FallbackDomainConfig.exactDungeonIds(
                            40796,
                            Set.of(5022),
                            240796001,
                            240796004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003},
                                    {1004, 1005, 1006}
                            })),

            // Derelict Masonry Dock / Domain of Blessing: Deepfire Construct II
            Map.entry(
                    40797,
                    FallbackDomainConfig.exactDungeonIds(
                            40797,
                            Set.of(5023),
                            240797001,
                            240797004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003},
                                    {1004, 1005, 1006}
                            })),

            // Derelict Masonry Dock / Domain of Blessing: Deepfire Construct III
            Map.entry(
                    40798,
                    FallbackDomainConfig.exactDungeonIds(
                            40798,
                            Set.of(5024),
                            240798001,
                            240798004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003},
                                    {1004, 1005, 1006}
                            })),

            // Derelict Masonry Dock / Domain of Blessing: Deepfire Construct IV
            Map.entry(
                    40799,
                    FallbackDomainConfig.exactDungeonIds(
                            40799,
                            Set.of(5025),
                            240799001,
                            240799004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001}
                            })),
			
			// Denouement of Sin / Domain of Blessing: Harmony I
			Map.entry(
					40780,
					FallbackDomainConfig.acceptAnyDungeonId(
							40780,
							240780001,
							240780004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002},
									{1003, 1004, 1005}
							})),

			// Denouement of Sin / Domain of Blessing: Harmony II
			Map.entry(
					40781,
					FallbackDomainConfig.acceptAnyDungeonId(
							40781,
							240781001,
							240781004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003},
									{1004, 1005, 1006}
							})),

			// Denouement of Sin / Domain of Blessing: Harmony III
			Map.entry(
					40782,
					FallbackDomainConfig.acceptAnyDungeonId(
							40782,
							240782001,
							240782004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003},
									{1004, 1005, 1006}
							})),

			// Denouement of Sin / Domain of Blessing: Harmony IV
			Map.entry(
					40783,
					FallbackDomainConfig.acceptAnyDungeonId(
							40783,
							240783001,
							240783004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003},
									{1004, 1005}
							})),
			
			// Faded Theater / Domain of Blessing: Variation I
			Map.entry(
					40788,
					FallbackDomainConfig.acceptAnyDungeonId(
							40788,
							240788001,
							240788004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008, 1009, 1010, 1011, 1012},
									{1013, 1014, 1015}
							})),

			// Faded Theater / Domain of Blessing: Variation II
			Map.entry(
					40789,
					FallbackDomainConfig.acceptAnyDungeonId(
							40789,
							240789001,
							240789004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004, 1005, 1006},
									{1007, 1008, 1009, 1010}
							})),

			// Faded Theater / Domain of Blessing: Variation III
			Map.entry(
					40790,
					FallbackDomainConfig.acceptAnyDungeonId(
							40790,
							240790001,
							240790004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001},
									{1002, 1003, 1004, 1005}
							})),

			// Faded Theater / Domain of Blessing: Variation IV
			Map.entry(
					40791,
					FallbackDomainConfig.acceptAnyDungeonId(
							40791,
							240791001,
							240791004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002},
									{1003, 1004, 1005}
							})),
			
			// Waterfall Wen / Domain of Blessing: Crumbling Assembly I
			Map.entry(
					40784,
					FallbackDomainConfig.exactDungeonIds(
							40784,
							Set.of(4484),
							240784001,
							240784004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008, 1009, 1010, 1011, 1012},
									{1013, 1014, 1015}
							})),

			// Waterfall Wen / Domain of Blessing: Crumbling Assembly II
			Map.entry(
					40785,
					FallbackDomainConfig.exactDungeonIds(
							40785,
							Set.of(4485),
							240785001,
							240785004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004, 1005, 1006, 1007, 1008, 1009, 1010, 1011, 1012},
									{1013, 1014, 1015}
							})),

			// Waterfall Wen / Domain of Blessing: Crumbling Assembly III
			Map.entry(
					40786,
					FallbackDomainConfig.exactDungeonIds(
							40786,
							Set.of(4486),
							240786001,
							240786004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003},
									{1004, 1005, 1006}
							})),

			// Waterfall Wen / Domain of Blessing: Crumbling Assembly IV
			Map.entry(
					40787,
					FallbackDomainConfig.exactDungeonIds(
							40787,
							Set.of(4487),
							240787001,
							240787004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004},
									{1005, 1006}
							})),

			// Molten Iron Fortress / Domain of Blessing: Forsaken Rampart I
			Map.entry(
					40664,
					FallbackDomainConfig.exactDungeonIds(
							40664,
							Set.of(5064),
							240664001,
							240664004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004, 1005, 1006},
									{1007, 1008, 1009, 1010},
									{1011, 1012}
							})),

			// Molten Iron Fortress / Domain of Blessing: Forsaken Rampart II
			Map.entry(
					40665,
					FallbackDomainConfig.exactDungeonIds(
							40665,
							Set.of(5065),
							240665001,
							240665004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004, 1005},
									{1006, 1007, 1008, 1009}
							})),

			// Molten Iron Fortress / Domain of Blessing: Forsaken Rampart III
			Map.entry(
					40666,
					FallbackDomainConfig.exactDungeonIds(
							40666,
							Set.of(5066),
							240666001,
							240666004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002, 1003, 1004},
									{1005, 1006, 1007}
							})),

			// Molten Iron Fortress / Domain of Blessing: Forsaken Rampart IV
			Map.entry(
					40667,
					FallbackDomainConfig.exactDungeonIds(
							40667,
							Set.of(5067),
							240667001,
							240667004,
							STARTER_KEY_CONFIG_ID,
							300,
							new int[][] {
									{1001, 1002},
									{1003, 1004}
							})),
            // Frostladen Machinery / Domain of Blessing: Derivations From the Deep I
            Map.entry(
                    40810,
                    FallbackDomainConfig.exactDungeonIds(
                            40810,
                            Set.of(4665),
                            240810001,
                            240810004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003, 1004},
                                    {1005, 1006, 1007}
                            })),

            // Frostladen Machinery / Domain of Blessing: Derivations From the Deep II
            Map.entry(
                    40811,
                    FallbackDomainConfig.exactDungeonIds(
                            40811,
                            Set.of(4666),
                            240811001,
                            240811004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003, 1004},
                                    {1005, 1006, 1007}
                            })),

            // Frostladen Machinery / Domain of Blessing: Derivations From the Deep III
            Map.entry(
                    40812,
                    FallbackDomainConfig.exactDungeonIds(
                            40812,
                            Set.of(4667),
                            240812001,
                            240812004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002}
                            })),

            // Frostladen Machinery / Domain of Blessing: Derivations From the Deep IV
            Map.entry(
                    40813,
                    FallbackDomainConfig.exactDungeonIds(
                            40813,
                            Set.of(4668),
                            240813001,
                            240813004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001}
                            })),
            // Moonchild's Treasures / Domain of Blessing: Sacred Vault I
            Map.entry(
                    40820,
                    FallbackDomainConfig.exactDungeonIds(
                            40820,
                            Set.of(4683),
                            240820001,
                            240820004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003, 1004},
                                    {1005, 1006, 1007}
                            })),

            // Moonchild's Treasures / Domain of Blessing: Sacred Vault II
            Map.entry(
                    40821,
                    FallbackDomainConfig.exactDungeonIds(
                            40821,
                            Set.of(4684),
                            240821001,
                            240821004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003, 1004},
                                    {1005, 1006, 1007}
                            })),

            // Moonchild's Treasures / Domain of Blessing: Sacred Vault III
            Map.entry(
                    40822,
                    FallbackDomainConfig.exactDungeonIds(
                            40822,
                            Set.of(4685),
                            240822001,
                            240822004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003, 1004},
                                    {1005, 1006, 1007}
                            })),

            // Moonchild's Treasures / Domain of Blessing: Sacred Vault IV
            Map.entry(
                    40823,
                    FallbackDomainConfig.exactDungeonIds(
                            40823,
                            Set.of(4686),
                            240823001,
                            240823004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002, 1003},
                                    {1004, 1005, 1006}
                            })),
							
            // Thorny Crown of the Mountain Wind / Domain of Blessing: Minstrel's Peak I
            Map.entry(
                    40824,
                    FallbackDomainConfig.exactDungeonIds(
                            40824,
                            Set.of(4687),
                            240824001,
                            240824004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002},
                                    {1003}
                            })),

            // Thorny Crown of the Mountain Wind / Domain of Blessing: Minstrel's Peak II
            Map.entry(
                    40825,
                    FallbackDomainConfig.exactDungeonIds(
                            40825,
                            Set.of(4688),
                            240825001,
                            240825004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001}
                            })),

            // Thorny Crown of the Mountain Wind / Domain of Blessing: Minstrel's Peak III
            Map.entry(
                    40826,
                    FallbackDomainConfig.exactDungeonIds(
                            40826,
                            Set.of(4689),
                            240826001,
                            240826004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001}
                            })),

            // Thorny Crown of the Mountain Wind / Domain of Blessing: Minstrel's Peak IV
            Map.entry(
                    40827,
                    FallbackDomainConfig.exactDungeonIds(
                            40827,
                            Set.of(4690),
                            240827001,
                            240827004,
                            STARTER_KEY_CONFIG_ID,
                            300,
                            new int[][] {
                                    {1001, 1002}
                            })));


    private MissingDomainFallbackManager() {}

    private static FallbackDomainConfig configFor(DungeonData dungeon) {
        int sceneId = dungeon.getSceneId();
        var material = MaterialDomainFallback.encounterFor(dungeon);
        if (material != null) {
            int groupBase = (200000 + sceneId) * 1000;
            return FallbackDomainConfig.acceptAnyDungeonId(sceneId, groupBase + 1, groupBase + 4,
                    STARTER_KEY_CONFIG_ID, 300, material.spawnConfigIds());
        }
        if (ArtifactDomainFallback.supports(dungeon) && sceneId >= 40828 && sceneId <= 40831) {
            int groupBase = (200000 + sceneId) * 1000;
            int[][] waves = switch (sceneId) {
                case 40829 -> new int[][] {{1001, 1002, 1003}, {1004, 1005}};
                case 40830 -> new int[][] {{1001, 1002}, {1003}};
                default -> new int[][] {{1001, 1002}, {1003, 1004}};
            };
            return FallbackDomainConfig.exactDungeonIds(
                    sceneId, Set.of(4703 + sceneId - 40828), groupBase + 1, groupBase + 4,
                    STARTER_KEY_CONFIG_ID, 300, waves);
        }
        return CONFIGS_BY_SCENE.get(sceneId);
    }

    public static int getStatueDropOverride(int dungeonId) {
		return switch (dungeonId) {
			// City of Gold / Domain of Blessing: Desert Citadel I-IV
			case 5060 -> 85333500;
			case 5061 -> 85334000;
			case 5062 -> 85334500;
			case 5063 -> 85335500;

			// Molten Iron Fortress / Domain of Blessing: Forsaken Rampart I-IV
			case 5064 -> 85343500;
			case 5065 -> 85344000;
			case 5066 -> 85344500;
			case 5067 -> 85345500;

			default -> 0;
		};
	}



    public static void install(Scene scene, DungeonData dungeonData) {
        if (scene == null || dungeonData == null) {
            return;
        }

        FallbackDomainConfig config = configFor(dungeonData);
        if (config == null) {
            return;
        }

        if (!config.acceptsDungeonId(dungeonData.getId())) {
			Grasscutter.getLogger()
					.warn(
							"[MissingDomainFallback] Scene {} matched fallback config, but dungeon id {} is not in the allowed list {}.",
							scene.getId(),
							dungeonData.getId(),
							config.allowedDungeonIds);
			return;
		}

        var dungeon = scene.getDungeonManager();
        if (dungeon == null) return;
        scene.runWhenHostInitialized(() -> dungeon.whenDomainPrepared(
                () -> scheduleForRun(scene, dungeon, () -> prepareFallbackDomain(scene, dungeon, config))));
    }

    public static boolean handleSelectWorktopOption(Scene scene, GameEntity entity, int optionId) {
        if (scene == null || entity == null || optionId != START_OPTION_ID) {
            return false;
        }

        if (!(entity instanceof EntityGadget gadget)) {
            return false;
        }

        synchronized (scene) {
            var dungeon = scene.getDungeonManager();
            if (dungeon == null) return false;
            var config = configFor(dungeon.getDungeonData());
            if (config == null || !config.acceptsDungeonId(dungeon.getDungeonData().getId())
                    || gadget.getGroupId() != config.combatGroupId
                    || gadget.getConfigId() != config.starterKeyConfigId) {
                return false;
            }
            if (dungeon.isEnded() || scene.getEntityById(gadget.getId()) != gadget
                    || scene.getChallenge() != null && scene.getChallenge().inProgress()) {
                return true;
            }
            var meta = gadget.getMetaGadget();
            var group = meta != null ? meta.group : null;
            // The fallback key carries its temporary combat group as gadget metadata.
            var material = MaterialDomainFallback.encounterFor(dungeon.getDungeonData());
            boolean temporaryGroup = (material != null || ArtifactDomainFallback.supports(dungeon.getDungeonData()))
                    && group != null && !group.isLoaded();
            if (material != null && !temporaryGroup) return true;
            if (!temporaryGroup) {
                group = scene.getScriptManager().getGroupById(config.combatGroupId);
            }
            int replacementStride = material != null && material.replaceEachKill() ? config.waves[0].length : 0;
            if (group != null && startFallback(scene, config, group, temporaryGroup, replacementStride)) {
                scene.removeEntity(gadget, VisionType.VisionType_VISION_REMOVE);
            }
            return true;
        }
    }

    private static void scheduleForRun(Scene scene, DungeonManager dungeon, Runnable task) {
        var server = scene.getWorld().getServer();
        if (server == null) return;
        server.getScheduler().scheduleDelayedTask(() -> {
            // Scene removal and script destruction take the same monitor.
            synchronized (scene) {
                if (scene.getDungeonManager() == dungeon && !scene.getScriptManager().isDestroyed()) {
                    task.run();
                }
            }
        }, 1);
    }

    private static void prepareFallbackDomain(Scene scene, DungeonManager dungeon, FallbackDomainConfig config) {
        var data = dungeon.getDungeonData();
        var material = MaterialDomainFallback.encounterFor(data);
        if (material != null) {
            prepareMaterialDomain(scene, data, material, config);
            return;
        }
        if (ArtifactDomainFallback.supports(data)) {
            var scripts = scene.getScriptManager();
            var combat = scripts.getGroupById(config.combatGroupId);
            var reward = scripts.getGroupById(config.rewardGroupId);
            if (combat == null || combat.gadgets == null || combat.monsters == null
                    || reward == null || reward.gadgets == null) {
                ArtifactDomainFallback.prepare(scene, data, config.combatGroupId, config.rewardGroupId,
                        config.starterKeyConfigId, START_OPTION_ID, config.waves);
                return;
            }
        }
        loadGroup(scene, config.combatGroupId);
        loadGroup(scene, config.rewardGroupId);

        scheduleForRun(scene, dungeon, () -> setupStarterKey(scene, config));
    }

    private static void prepareMaterialDomain(
            Scene scene, DungeonData data, MaterialDomainFallback.Encounter material, FallbackDomainConfig config) {
        Position entrance = data.getStartPosition();
        if (entrance == null) return;
        retireScriptGroup(scene, config.combatGroupId);
        retireScriptGroup(scene, config.rewardGroupId);
        int[] monsters = Arrays.stream(material.monsters()).flatMapToInt(Arrays::stream).toArray();
        prepareEncounter(scene, data, config.combatGroupId, config.rewardGroupId,
                config.starterKeyConfigId, START_OPTION_ID, config.waves, monsters,
                MaterialDomainFallback.keyPosition(config.sceneId, entrance),
                MaterialDomainFallback.rewardStatueId(config.sceneId),
                MaterialDomainFallback.rewardPosition(config.sceneId));
    }

    static boolean prepareEncounter(
            Scene scene, DungeonData dungeon, int combatGroupId, int rewardGroupId,
            int keyConfigId, int startOption, int[][] waves, int[] monsters, Position keyPosition,
            int rewardGadgetId, Position rewardPosition) {
        if (monsters.length == 0
                || Arrays.stream(monsters).anyMatch(id -> !GameData.getMonsterDataMap().containsKey(id))) {
            Grasscutter.getLogger().warn("Missing monsters for dungeon {}", dungeon.getId());
            return false;
        }
        SceneGroup group = SceneGroup.of(combatGroupId);
        group.block_id = scene.getId();
        group.monsters = new HashMap<>();
        int monsterIndex = 0;
        for (int[] wave : waves) {
            for (int slot = 0; slot < wave.length; slot++) {
                var monster = new SceneMonster();
                monster.config_id = wave[slot];
                monster.monster_id = monsters[monsterIndex++ % monsters.length];
                monster.pos = new Position(
                        keyPosition.getX() + (slot - (wave.length - 1) / 2f) * 4,
                        keyPosition.getY() + 0.3f,
                        keyPosition.getZ() - 6);
                monster.rot = new Position();
                monster.level = dungeon.getShowLevel();
                monster.affix = List.of();
                monster.group = group;
                group.monsters.put(monster.config_id, monster);
            }
        }

        var key = createGadget(scene, group, keyConfigId, 70360010, keyPosition);
        var rewardGroup = SceneGroup.of(rewardGroupId);
        rewardGroup.block_id = group.block_id;
        var tree = createGadget(scene, rewardGroup, 4001, rewardGadgetId, rewardPosition);
        if (key == null || !(key.getContent() instanceof GadgetWorktop worktop) || tree == null) {
            Grasscutter.getLogger().warn("Missing challenge gadgets for dungeon {}", dungeon.getId());
            return false;
        }
        worktop.addWorktopOptions(new int[] {startOption});
        tree.setInteractEnabled(false);
        scene.addEntity(tree);
        scene.addEntity(key);
        Grasscutter.getLogger().info("Prepared fallback dungeon {} in arena {}",
                dungeon.getId(), DomainDungeonHelper.resolveClientSceneId(scene.getId()));
        return true;
    }

    private static EntityGadget createGadget(
            Scene scene, SceneGroup group, int configId, int gadgetId, Position position) {
        var gadget = new SceneGadget();
        gadget.config_id = configId;
        gadget.gadget_id = gadgetId;
        gadget.pos = position;
        gadget.rot = new Position();
        gadget.level = 1;
        gadget.group = group;
        return scene.getScriptManager().createGadget(group.id, group.block_id, gadget);
    }

    private static void retireScriptGroup(Scene scene, int groupId) {
        // Some packs contain old compatibility groups with placeholder enemies and a second tree.
        for (var block : scene.getScriptManager().getBlocks().values()) {
            scene.loadBlock(block);
            var group = block.groups != null ? block.groups.get(groupId) : null;
            if (group == null) continue;
            group.dynamic_load = true;
            if (scene.getLoadedGroups().contains(group)) scene.unloadGroup(block, groupId);
            return;
        }
    }

    private static void setupStarterKey(Scene scene, FallbackDomainConfig config) {
        GameEntity entity = scene.getEntityByConfigId(config.starterKeyConfigId, config.combatGroupId);
        EntityGadget gadget;

        if (entity instanceof EntityGadget initialGadget) {
            gadget = initialGadget;
        } else {
            // Some imported domain scenes can have the group metadata loaded, but their initial suite may not be refreshed before this callback runs.
            // Force suite 1 once, then check again.
            Grasscutter.getLogger()
                    .warn(
                            "[MissingDomainFallback] Starter key config {} was not present in scene {} group {}. Forcing suite refresh once.",
                            config.starterKeyConfigId,
                            config.sceneId,
                            config.combatGroupId);

            SceneGroup group = scene.getScriptManager().getGroupById(config.combatGroupId);
            if (group != null) {
                group.dynamic_load = true;
                group.dontUnload = true;
                scene.getScriptManager().refreshGroupSuite(config.combatGroupId, 1);
            }

            entity = scene.getEntityByConfigId(config.starterKeyConfigId, config.combatGroupId);
            if (!(entity instanceof EntityGadget refreshedGadget)) {
                Grasscutter.getLogger()
                        .warn(
                                "[MissingDomainFallback] Starter key config {} still not found in scene {} group {} after suite refresh.",
                                config.starterKeyConfigId,
                                config.sceneId,
                                config.combatGroupId);
                return;
            }

            gadget = refreshedGadget;
        }

        if (!(gadget.getContent() instanceof GadgetWorktop worktop)) {
            Grasscutter.getLogger()
                    .warn(
                            "[MissingDomainFallback] Starter key config {} in scene {} is not a worktop gadget.",
                            config.starterKeyConfigId,
                            config.sceneId);
            return;
        }

        worktop.addWorktopOptions(new int[] {START_OPTION_ID});
        scene.broadcastPacket(new PacketWorktopOptionNotify(gadget));

        Grasscutter.getLogger()
                .info(
                        "[MissingDomainFallback] Starter key armed for scene {}.",
                        config.sceneId);
    }

    private static boolean startFallback(
            Scene scene, FallbackDomainConfig config, SceneGroup combatGroup,
            boolean temporaryGroup, int replacementStride) {
        int totalMonsterCount = config.totalMonsterCount();

        WorldChallenge challenge =
                new FallbackWaveChallenge(
                        scene,
                        combatGroup,
                        LOCAL_CHALLENGE_ID,
                        CHALLENGE_DATA_ID,
                        config.timeLimitSeconds,
                        totalMonsterCount,
                        config,
                        temporaryGroup ? scene.getDungeonManager() : null,
                        replacementStride);

        Grasscutter.getLogger()
                .info(
                        "[MissingDomainFallback] Starting fallback wave challenge for scene {} with {} total monsters.",
                        config.sceneId,
                        totalMonsterCount);

        scene.setChallenge(challenge);
        challenge.start();
        if (!challenge.inProgress()) return false;

        spawnWave(scene, combatGroup, config, 0);
        return true;
    }

    private static void loadGroup(Scene scene, int groupId) {
        if (scene == null || scene.getScriptManager() == null) {
            return;
        }

        SceneGroup group = scene.getScriptManager().getGroupById(groupId);
        if (group == null) {
            Grasscutter.getLogger()
                    .warn(
                            "[MissingDomainFallback] Could not find fallback group {} in scene {}.",
                            groupId,
                            scene.getId());
            return;
        }

        // These fallback groups are intentionally loaded by Java, not by normal player-proximity scene grids. 
		// Keep them alive so Scene.checkGroups() cannot unload them between the loadDynamicGroup() call and the starter-key setup callback.
        group.dynamic_load = true;
        group.dontUnload = true;

        int suite = scene.loadDynamicGroup(groupId);
        if (suite < 0) {
            Grasscutter.getLogger()
                    .warn(
                            "[MissingDomainFallback] Could not load fallback group {} in scene {}.",
                            groupId,
                            scene.getId());
        }
    }

    private static void spawnWave(Scene scene, SceneGroup group, FallbackDomainConfig config, int waveIndex) {
        if (scene == null || group == null || config == null) {
            return;
        }

        if (waveIndex < 0 || waveIndex >= config.waves.length) {
            return;
        }

        int[] wave = config.waves[waveIndex];

        Grasscutter.getLogger()
                .info(
                        "[MissingDomainFallback] Spawning wave {}/{} for scene {} with {} monsters.",
                        waveIndex + 1,
                        config.waves.length,
                        config.sceneId,
                        wave.length);

        for (int configId : wave) {
            spawnMonster(scene, group, configId);
        }
    }

    private static void spawnMonster(Scene scene, SceneGroup group, int configId) {
        if (group == null || group.monsters == null || !group.monsters.containsKey(configId)) {
            Grasscutter.getLogger()
                    .warn(
                            "[MissingDomainFallback] Monster config {} not found in group {}.",
                            configId,
                            group != null ? group.id : 0);
            return;
        }

        EntityMonster monster =
                scene.getScriptManager()
                        .createMonster(group.id, group.block_id, group.monsters.get(configId));

        if (monster == null) {
            Grasscutter.getLogger()
                    .warn(
                            "[MissingDomainFallback] Failed to create monster config {} in group {}.",
                            configId,
                            group.id);
            return;
        }

        int element = MaterialDomainFallback.volkodlakElement(scene.getId(), monster.getMonsterData().getId());
        if (element >= 0) monster.getGlobalAbilityValues().put("GV_Vulkodlak_ElementType", (float) element);
        scene.addEntity(monster);
        if (element >= 0) {
            scene.broadcastPacket(new PacketServerGlobalValueChangeNotify(monster, "GV_Vulkodlak_ElementType", element));
        }
    }

    private static final class FallbackWaveChallenge extends WorldChallenge {
        private final FallbackDomainConfig config;
        private final DungeonManager temporaryGroupDungeon;
        private final int replacementStride;
        private int currentWaveIndex;
        private int currentWaveKillCount;

        private FallbackWaveChallenge(
                Scene scene,
                SceneGroup group,
                int challengeIndex,
                int challengeId,
                int timeLimitSeconds,
                int totalMonsterCount,
                FallbackDomainConfig config,
                DungeonManager temporaryGroupDungeon,
                int replacementStride) {
            super(
                    scene,
                    group,
                    challengeId,
                    challengeIndex,
                    List.of(totalMonsterCount, timeLimitSeconds),
                    timeLimitSeconds,
                    totalMonsterCount,
                    List.of(new KillMonsterCountTrigger(), new InTimeTrigger()));

            this.config = config;
            this.temporaryGroupDungeon = temporaryGroupDungeon;
            this.replacementStride = replacementStride;
            this.currentWaveIndex = 0;
            this.currentWaveKillCount = 0;
        }

        @Override
        public void fail() {
            super.fail();
            if (!isSuccess() && temporaryGroupDungeon != null
                    && getScene().getDungeonManager() == temporaryGroupDungeon) {
                temporaryGroupDungeon.failDungeon();
            }
        }

        @Override
        public void onMonsterDeath(EntityMonster monster) {
            if (!inProgress()) {
                return;
            }

            if (monster == null || monster.getGroupId() != getGroup().id) {
                return;
            }

            super.onMonsterDeath(monster);

            // If the previous call finished the whole challenge, do not spawn another wave.
            if (!inProgress()) {
                return;
            }

            if (replacementStride > 0) {
                int nextConfigId = monster.getConfigId() + replacementStride;
                if (getGroup().monsters.containsKey(nextConfigId)) {
                    scheduleSpawn(() -> spawnMonster(getScene(), getGroup(), nextConfigId));
                }
                return;
            }
            this.currentWaveKillCount++;

            if (this.currentWaveIndex >= this.config.waves.length) {
                return;
            }

            int currentWaveSize = this.config.waves[this.currentWaveIndex].length;
            if (this.currentWaveKillCount < currentWaveSize) {
                return;
            }

            this.currentWaveIndex++;
            this.currentWaveKillCount = 0;

            if (this.currentWaveIndex >= this.config.waves.length) {
                return;
            }

            int nextWaveIndex = this.currentWaveIndex;

            scheduleSpawn(() -> spawnWave(getScene(), getGroup(), this.config, nextWaveIndex));
        }

        private void scheduleSpawn(Runnable spawn) {
            getScene().getWorld().getServer().getScheduler().scheduleDelayedTask(() -> {
                synchronized (getScene()) {
                    if (getScene().getChallenge() == this && inProgress()
                            && !getScene().getScriptManager().isDestroyed()) {
                        spawn.run();
                    }
                }
            }, 1);
        }
    }

    private static final class FallbackDomainConfig {
		private final int sceneId;
		private final Set<Integer> allowedDungeonIds;
		private final boolean acceptAnyDungeonId;
		private final int combatGroupId;
		private final int rewardGroupId;
		private final int starterKeyConfigId;
		private final int timeLimitSeconds;
		private final int[][] waves;

		private static FallbackDomainConfig exactDungeonIds(
				int sceneId,
				Set<Integer> allowedDungeonIds,
				int combatGroupId,
				int rewardGroupId,
				int starterKeyConfigId,
				int timeLimitSeconds,
				int[][] waves) {
			return new FallbackDomainConfig(
					sceneId,
					allowedDungeonIds,
					false,
					combatGroupId,
					rewardGroupId,
					starterKeyConfigId,
					timeLimitSeconds,
					waves);
		}

		private static FallbackDomainConfig acceptAnyDungeonId(
				int sceneId,
				int combatGroupId,
				int rewardGroupId,
				int starterKeyConfigId,
				int timeLimitSeconds,
				int[][] waves) {
			return new FallbackDomainConfig(
					sceneId,
					Set.of(),
					true,
					combatGroupId,
					rewardGroupId,
					starterKeyConfigId,
					timeLimitSeconds,
					waves);
		}

		private FallbackDomainConfig(
				int sceneId,
				Set<Integer> allowedDungeonIds,
				boolean acceptAnyDungeonId,
				int combatGroupId,
				int rewardGroupId,
				int starterKeyConfigId,
				int timeLimitSeconds,
				int[][] waves) {
			this.sceneId = sceneId;
			this.allowedDungeonIds = allowedDungeonIds;
			this.acceptAnyDungeonId = acceptAnyDungeonId;
			this.combatGroupId = combatGroupId;
			this.rewardGroupId = rewardGroupId;
			this.starterKeyConfigId = starterKeyConfigId;
			this.timeLimitSeconds = timeLimitSeconds;
			this.waves = waves;
		}

		private boolean acceptsDungeonId(int dungeonId) {
			return this.acceptAnyDungeonId || this.allowedDungeonIds.contains(dungeonId);
		}

		private int totalMonsterCount() {
			return Arrays.stream(this.waves).mapToInt(wave -> wave.length).sum();
		}
	}
}
