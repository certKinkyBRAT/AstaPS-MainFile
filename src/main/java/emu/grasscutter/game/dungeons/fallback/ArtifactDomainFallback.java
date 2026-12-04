package emu.grasscutter.game.dungeons.fallback;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.dungeons.DomainDungeonHelper;
import emu.grasscutter.game.dungeons.enums.DungeonSubType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import java.util.Arrays;

/** Supplies combat for artifact scenes that ship an arena but no usable group scripts. */
final class ArtifactDomainFallback {
    private static final int REWARD_STATUE_GADGET_ID = 70340014;
    private static final int FIRE_REWARD_STATUE_GADGET_ID = 70340012;
    private static final int DUNGEON_QUIT_POINT_ID = 1;

    private ArtifactDomainFallback() {}

    static boolean supports(DungeonData dungeon) {
        return dungeon.getSubType() == DungeonSubType.DUNGEON_SUB_RELIQUARY
                && (dungeon.getSceneId() >= 40780 && dungeon.getSceneId() <= 40799
                        || DomainDungeonHelper.usesRemappedArtifactArena(dungeon));
    }

    static boolean prepare(
            Scene scene, DungeonData dungeon, int combatGroupId, int rewardGroupId,
            int keyConfigId, int startOption, int[][] waves) {
        int[] monsters = monsterOrder(dungeon);
        if (!DomainDungeonHelper.usesRemappedArtifactArena(dungeon)) {
            monsters = Arrays.stream(monsters).filter(GameData.getMonsterDataMap()::containsKey).toArray();
        }
        Position entrance = dungeon.getStartPosition();
        int arena = DomainDungeonHelper.resolveClientSceneId(dungeon.getSceneId());
        return entrance != null && MissingDomainFallbackManager.prepareEncounter(scene, dungeon, combatGroupId, rewardGroupId,
                keyConfigId, startOption, waves, monsters, keyPosition(arena, entrance),
                rewardStatueId(arena), rewardPosition(arena));
    }

    private static Position keyPosition(int arenaId, Position entrance) {
        // The Natlan layouts center the combat floor at (500, 500) in X/Z.
        if (arenaId >= 40792 && arenaId <= 40799) {
            return new Position(500, entrance.getY(), 500);
        }
        // The reused arenas and Fontaine use a combat floor centered at (0, 0).
        return new Position(0, entrance.getY(), 0);
    }

    static Position rewardPosition(int arenaId) {
        if (arenaId == 40506) {
            return new Position(0.270f, 0.130f, -69.680f);
        }
        if (arenaId >= 40792 && arenaId <= 40799) {
            // At Sanctum the trunk interaction needs to sit on the approach side of the
            // platform. Placing a separate marker above that spot did not expose a prompt.
            boolean sanctum = isSanctumArena(arenaId);
            float distanceFromExit = sanctum ? 14.65f : 10;
            float heightBelowExit = sanctum ? 2.35f : 3.1f;
            var exit = GameData.getScenePointEntryById(arenaId, DUNGEON_QUIT_POINT_ID);
            if (exit != null && "DungeonQuitPoint".equals(exit.getPointData().getType())) {
                var position = exit.getPointData().getPos();
                if (position != null) {
                    return new Position(position.getX(), position.getY() - heightBelowExit,
                            position.getZ() + distanceFromExit);
                }
            }
            // Use the corresponding tier's layout when the scene-point file is missing.
            return sanctum
                    ? new Position(500, 69.84f, 458.38f)
                    : new Position(500, 49.65f, 455.97f);
        }
        // Fontaine shares its rear platform layout with reference scenes 40754–40757.
        return new Position(0, 8.780f, -46.300f);
    }

    static int rewardStatueId(int arenaId) {
        return arenaId == 40506 || isSanctumArena(arenaId)
                ? FIRE_REWARD_STATUE_GADGET_ID : REWARD_STATUE_GADGET_ID;
    }

    private static boolean isSanctumArena(int arenaId) {
        return arenaId >= 40792 && arenaId <= 40795;
    }

    static int[] monsterOrder(DungeonData dungeon) {
        // This order follows the wave sizes in MissingDomainFallbackManager.
        // Region-specific previews are absent from some resource packs.
        switch (dungeon.getId()) {
            case 4665, 4666:
                // Bombardiers and Medics, then Grenadiers and an elite Landcruiser.
                return new int[] {23078101, 23078101, 23076101, 23076101, 23073101, 23073101, 23085201};
            case 4667:
                return new int[] {22130101, 22130201}; // Wilderness Exiles
            case 4668:
                return new int[] {22131001}; // Wilderness Hunter
            case 4683, 4684, 4685:
                // Vanguards and Storm Landcruisers, then a Fireblade and Ground Effect Landcruisers.
                return new int[] {23074101, 23074101, 23080301, 23080301, 23079101, 23080501, 23080501};
            case 4686:
                return new int[] {22140101, 22140101, 22140101, 22140101, 22140101, 22140101};
            case 4687:
                return new int[] {21020201, 21020201, 21040201};
            case 4688:
                return new int[] {21020501};
            case 4689:
                return new int[] {24030201};
            case 4690:
                return new int[] {24110101, 24110101};
            case 4703:
                return new int[] {25131301, 25131301, 25131301, 25131301}; // Geo Volkodlak Bashers
            case 4704:
                return new int[] {25135001, 25135001, 25135001, 26310301, 26310301};
            case 4705:
                return new int[] {26310201, 26310301, 26310401};
            case 4706:
                return new int[] {25135001, 25135101, 26310401, 26310101};
            case 5022:
                return new int[] {26250101, 26250101, 26250101, 26250101, 26250101, 26250201};
            case 5023:
                return new int[] {25502401, 25502401, 25504301, 25505301, 25505301, 25511101};
            case 5024:
                return new int[] {25502401, 25502401, 25511101, 25511201, 25511201, 25511101};
            case 5025:
                return new int[] {26290101};
            default:
                break;
        }
        int[] preview = dungeon.getPreviewMonsterList();
        if (preview != null && preview.length > 0) {
            return preview;
        }
        int sceneId = dungeon.getSceneId();
        if (sceneId <= 40795) {
            return new int[] {26270101, 26270201, 26270301};
        }
        return new int[] {24010101, 24060101, 24061201};
    }
}
