package emu.grasscutter.game.tower;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.props.MonsterType;
import java.util.List;

public final class TowerFloorTwelve {
    // Large ruin machines that can spawn independently of boss-specific scene gadgets.
    private static final List<Integer> LARGE_MONSTERS = List.of(24010101, 24010201, 24010301);

    private TowerFloorTwelve() {}

    public static MonsterData selectMonster(int authoredId) {
        var monsters = GameData.getMonsterDataMap();
        var authored = monsters.get(authoredId);
        if (authored != null
                && (LARGE_MONSTERS.contains(authoredId)
                        || (authored.getType() == MonsterType.MONSTER_BOSS
                                && (authored.getMonsterName() == null
                                        || !authored.getMonsterName().startsWith("Samurai_Ningyo"))))) {
            return authored;
        }

        // Keep the original Lua config ID and wave size. Only the spawned monster template changes.
        int start = Math.floorMod(authoredId / 100, LARGE_MONSTERS.size());
        for (int offset = 0; offset < LARGE_MONSTERS.size(); offset++) {
            var replacement = monsters.get(LARGE_MONSTERS.get((start + offset) % LARGE_MONSTERS.size()).intValue());
            if (replacement != null) return replacement;
        }
        return authored;
    }
}
