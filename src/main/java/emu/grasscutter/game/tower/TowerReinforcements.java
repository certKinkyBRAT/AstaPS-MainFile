package emu.grasscutter.game.tower;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.challenge.trigger.ChallengeTrigger;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class TowerReinforcements extends ChallengeTrigger {
    private static final int MINIMUM_KILLS_PER_HALF = 14;
    private static final int WAVE_SIZE = 4;
    // Sumeru Eremites, a Fontaine land crab, and a Nod-Krai Oprichnik.
    // Wild Hunt's fake-death phase can stall a kill-count challenge.
    private static final List<Integer> ENEMIES = List.of(
            25210101, 25210201, 26160102, 23070101);
    // Jadeplume Terrorshroom, Emperor of Fire and Iron, and Legatus Golem.
    private static final List<Integer> BOSSES = List.of(26110101, 26170101, 26140101);

    private final int authoredCount;
    private final List<MonsterData> roster;

    private TowerReinforcements(int authoredCount, List<MonsterData> roster) {
        this.authoredCount = authoredCount;
        this.roster = roster;
    }

    public static TowerReinforcements plan(Scene scene, int authoredCount) {
        var dungeon = scene.getDungeonManager();
        if (authoredCount <= 0 || dungeon == null || !dungeon.isTowerDungeon()
                || scene.getPlayers().isEmpty()) return null;
        var tower = scene.getPlayers().getFirst().getTowerManager();
        int floor = tower.getCurrentFloorNumber();
        if (floor < 9 || floor > 11) return null;

        var enemies = available(ENEMIES);
        var bosses = available(BOSSES);
        if (enemies.isEmpty()) return null;
        int seed = scene.getId() + floor + tower.getCurrentLevel() + tower.getTowerData().abyssTempTeamIndex;
        int extra = Math.max(1, MINIMUM_KILLS_PER_HALF - authoredCount);
        var roster = new ArrayList<MonsterData>(extra);
        for (int i = 0; i < extra; i++) {
            roster.add(enemies.get(Math.floorMod(seed + i, enemies.size())));
        }
        if (floor >= 10 && tower.getCurrentLevel() == 3 && !bosses.isEmpty()) {
            roster.set(roster.size() - 1, bosses.get(Math.floorMod(seed, bosses.size())));
        }
        return new TowerReinforcements(authoredCount, roster);
    }

    private static List<MonsterData> available(List<Integer> ids) {
        return ids.stream().map(id -> GameData.getMonsterDataMap().get(id.intValue()))
                .filter(Objects::nonNull).toList();
    }

    public int size() {
        return roster.size();
    }

    @Override
    public void onMonsterDeath(WorldChallenge challenge, EntityMonster defeated) {
        // This trigger runs before the kill counter increments.
        int waveStart = challenge.getScore().get() + 1 - authoredCount;
        if (waveStart < 0 || waveStart >= roster.size() || waveStart % WAVE_SIZE != 0) return;
        var scene = challenge.getScene();
        var wave = new ArrayList<EntityMonster>();
        for (int i = waveStart; i < Math.min(waveStart + WAVE_SIZE, roster.size()); i++) {
            int slot = i - waveStart;
            var position = new Position(defeated.getPosition())
                    .add(new Position((slot % 2) * 3f, 0, (slot / 2) * 3f));
            var monster = new EntityMonster(scene, roster.get(i), position,
                    new Position(defeated.getRotation()), defeated.getLevel());
            monster.setGroupId(challenge.getGroup().id);
            monster.setBlockId(defeated.getBlockId());
            monster.setConfigId(1_900_000 + i);
            wave.add(monster);
        }
        scene.addEntities(wave);
    }
}
