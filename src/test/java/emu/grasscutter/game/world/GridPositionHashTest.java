package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class GridPositionHashTest {
    @Test
    void distributesSceneCellsAndStillFindsEquivalentKeys() {
        var cells = new HashMap<GridPosition, Integer>();
        var hashes = new HashSet<Integer>();
        for (int width : new int[] {20, 50, 100}) {
            for (int x = -64; x < 64; x++) {
                for (int z = -64; z < 64; z++) {
                    var cell = new GridPosition(x, z, width);
                    cells.put(cell, x + z);
                    hashes.add(cell.hashCode());
                }
            }
        }

        assertEquals(49_152, cells.size());
        assertTrue(hashes.size() > cells.size() * 0.98);
        assertEquals(-12, cells.get(new GridPosition(-7, -5, 50)));
    }
}
