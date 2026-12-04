package emu.grasscutter.game.managers.blossom;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

final class RecoveredBlossomCamps {
    private record Anchor(double x, double y, double z) {
        LuaTable positionToLua() {
            var pos = new LuaTable();
            pos.set("x", LuaValue.valueOf(x));
            pos.set("y", LuaValue.valueOf(y));
            pos.set("z", LuaValue.valueOf(z));
            return pos;
        }

        LuaTable toLua() {
            var rot = new LuaTable();
            rot.set("y", 0);
            var anchor = new LuaTable();
            anchor.set("pos", positionToLua());
            anchor.set("rot", rot);
            return anchor;
        }
    }

    record Camp(int reward, int[] configs, Anchor anchor, int[][] waves, List<Anchor> spawnPoints) {
        Camp(int reward, int[] configs, Anchor anchor, int[][] waves) {
            this(reward, configs, anchor, waves, List.of());
        }

        Camp {
            if (Arrays.stream(waves).mapToInt(wave -> wave.length).sum() != configs.length)
                throw new IllegalArgumentException("Ley-line roster and config counts differ: " + reward);
            if (!spawnPoints.isEmpty() && Arrays.stream(waves).anyMatch(wave -> wave.length > spawnPoints.size()))
                throw new IllegalArgumentException("Not enough ley-line spawn points for a wave: " + reward);
        }

        int monsterCount() {
            return configs.length;
        }

        LuaTable toLua() {
            var data = new LuaTable();
            var waveTable = new LuaTable();
            for (int i = 0; i < waves.length; i++) waveTable.set(i + 1, array(waves[i]));
            data.set("waves", waveTable);
            data.set("configs", array(configs));
            if (anchor != null) data.set("anchor", anchor.toLua());
            if (!spawnPoints.isEmpty()) {
                var positions = new LuaTable(spawnPoints.size(), 0);
                for (int i = 0; i < spawnPoints.size(); i++)
                    positions.set(i + 1, spawnPoints.get(i).positionToLua());
                data.set("spawnPoints", positions);
            }
            return data;
        }

        private static LuaTable array(int[] numbers) {
            var result = new LuaTable(numbers.length, 0);
            for (int i = 0; i < numbers.length; i++) result.set(i + 1, LuaValue.valueOf(numbers[i]));
            return result;
        }
    }

    // Counts and group references are from BlossomGroups and LevelDesign. Enemy types and
    // wave breaks follow the observed encounters in Ley Line Outcrop, revision 2213442.
    // Supplemental anchors pair recorded th.gl positions with numbered in-game map captures.
    private static final Map<Integer, Camp> CAMPS = Map.ofEntries(
            // Fontaine successor X/Z comes from the numbered map locations. Ground heights
            // and open combat positions were sampled from the Fontaine terrain meshes.
            // Elynas. AppSample markers 65056–65060.
            imported(133403311, 311009, new int[] {311001, 311002, 311004, 311005, 311006},
                    new int[] {21020201, 21010101, 21010101}, new int[] {21040101, 21030601}),
            onTerrain(133403313, 313009, new Anchor(2520.39, 448.93, 4646.72),
                    List.of(new Anchor(2519.39, 449.83, 4642.72), new Anchor(2522.39, 449.91, 4650.72)),
                    new int[] {313001, 313002, 313005, 313006},
                    new int[] {24060401, 24060401}, new int[] {24061201, 24060701}),
            onTerrain(133403314, 314009, new Anchor(2423.60, 442.44, 4567.18),
                    List.of(new Anchor(2420.60, 444.23, 4571.18), new Anchor(2416.60, 444.33, 4569.18),
                            new Anchor(2412.60, 444.43, 4567.18), new Anchor(2424.60, 444.21, 4572.18)),
                    new int[] {314001, 314002, 314003, 314004, 314005, 314006},
                    new int[] {26160102, 26152102, 26152102, 26152102}, new int[] {26160102, 26160102}),
            onTerrain(133403317, 317009, new Anchor(2345.23, 455.42, 4549.81),
                    List.of(new Anchor(2354.23, 453.60, 4543.81), new Anchor(2350.23, 453.27, 4540.81)),
                    new int[] {317001, 317002, 317005, 317006},
                    new int[] {20051001, 20051001}, new int[] {20051001, 20051001}),
            onTerrain(133403316, 316009, new Anchor(2305.69, 469.84, 4604.97),
                    List.of(new Anchor(2305.69, 470.70, 4608.97), new Anchor(2301.69, 469.76, 4604.97),
                            new Anchor(2308.69, 471.38, 4610.97), new Anchor(2303.69, 470.14, 4600.97)),
                    new int[] {316001, 316002, 316003, 316004, 316005, 316006},
                    new int[] {25010201, 25010201, 25010501, 25030301}, new int[] {25030301, 25030201}),
            onTerrain(133403315, 315009, new Anchor(2382.89, 477.88, 4692.20),
                    List.of(new Anchor(2381.89, 478.58, 4688.20), new Anchor(2383.89, 478.78, 4696.20)),
                    new int[] {315001, 315002, 315005, 315006},
                    new int[] {24060801, 24060101}, new int[] {24061001, 24060101}),
            // Erinnyes Forest. The two middle anchors were measured while standing on the
            // surface above their map pins. The map mesh underestimates the heights there.
            onTerrain(133412176, 176009, new Anchor(3585.502, 462.072, 2932.922),
                    List.of(new Anchor(3582.50, 462.40, 2934.92), new Anchor(3589.50, 462.30, 2932.92)),
                    new int[] {176010, 176011, 176012, 176013},
                    new int[] {20051001, 20051001}, new int[] {20051001, 20051001}),
            onTerrain(133412177, 177009, new Anchor(3612.201, 483.126, 3011.763),
                    List.of(new Anchor(3615.70, 482.79, 3011.76), new Anchor(3609.20, 484.30, 3013.26)),
                    new int[] {177010, 177011, 177012, 177013},
                    new int[] {20051101, 20051101}, new int[] {20051101, 20051101}),
            onTerrain(133412178, 178009, new Anchor(3607.154, 499.915, 3077.438),
                    List.of(new Anchor(3610.15, 500.70, 3077.44), new Anchor(3608.65, 501.25, 3080.94),
                            new Anchor(3604.15, 500.13, 3079.94), new Anchor(3604.15, 499.03, 3075.44),
                            new Anchor(3608.65, 499.57, 3073.94)),
                    new int[] {178010, 178011, 178012, 178013, 178014, 178015, 178016},
                    new int[] {26152102, 26152102, 26152102, 26152102, 26152102},
                    new int[] {26160102, 26160102}),
            onTerrain(133412179, 179009, new Anchor(3667.30, 504.90, 3088.41),
                    List.of(new Anchor(3663.30, 504.80, 3087.41), new Anchor(3671.30, 505.00, 3089.41)),
                    new int[] {179010, 179011, 179012, 179013},
                    new int[] {26160202, 26160202}, new int[] {26160202, 26160202}),
            // Toyac Springs Northwest and Basin of Unnumbered Flames South.
            imported(133502486, 486009, new int[] {486001, 486002, 486003, 486006, 486011, 486012, 486013},
                    new int[] {25500101, 25500101, 26210101, 26210101, 26210101},
                    new int[] {25510601, 25510501}),
            imported(133501732, 732009, new int[] {732001, 732005},
                    new int[] {24090101}, new int[] {24090101}),
            anchored(133501731, 731009, -2222.001, 120.772, 9110.355,
                    new int[] {731001, 731002, 731003, 731004, 731005, 731006, 731012, 731014},
                    new int[] {25503101, 26220101, 26220201, 25510301},
                    new int[] {25503101, 26220101, 26220101, 26220201}),
            anchored(133501730, 730009, -2138.589, 119.059, 8945.718,
                    new int[] {730001, 730003, 730004, 730005, 730010, 730011, 730012, 730013},
                    new int[] {25501201, 26220101, 26220101, 25510401},
                    new int[] {26220101, 26220101, 26220201, 25510301}),
            anchored(133501729, 729009, -2077.625, 116.265, 8809.900,
                    new int[] {729010, 729011, 729012, 729013, 729014, 729015, 729016, 729017},
                    new int[] {26220101, 26220101, 26220201, 25510301},
                    new int[] {26220101, 26220201, 26220201, 25510301}),
            // Paha Isle.
            imported(133601247, 247009, new int[] {247001, 247002, 247003, 247004, 247005, 247006, 247010},
                    new int[] {23080201, 23080201, 23070101, 23070101},
                    new int[] {23080201, 23079201, 23072101}),
            anchored(133601257, 257009, 3135.877, 226.041, 9423.470,
                    new int[] {257001, 257003, 257004, 257010, 257011, 257013},
                    new int[] {23080102, 23080301, 23072101}, new int[] {23080301, 23079101, 23070101}),
            anchored(133601258, 258009, 3200.011, 235.609, 9460.824,
                    new int[] {258001, 258010}, new int[] {26300201}, new int[] {26300201}),
            anchored(133601256, 256009, 3231.484, 217.388, 9523.662,
                    new int[] {256001, 256002, 256003, 256004, 256010, 256011, 256012, 256013},
                    new int[] {23074101, 23074101, 23079301, 23080501},
                    new int[] {23074101, 23073101, 23079201, 23080401}),
            // Sretomorozsk.
            anchored(133708036, 36009, 7683.596, 201.620, 7539.825,
                    new int[] {36012, 36015, 36016, 36017, 36018, 36019},
                    new int[] {25131001, 25131401, 25131601}, new int[] {25131201, 25131201, 25131601}),
            anchored(133708018, 18009, 7820.403, 197.000, 7443.122,
                    new int[] {18010, 18011, 18012, 18013},
                    new int[] {25132601, 25132601}, new int[] {25132701, 25132701}),
            anchored(133708025, 25009, 7837.123, 200.495, 7266.273,
                    new int[] {25010, 25011, 25012, 25013},
                    new int[] {26310101, 26310101}, new int[] {26310301, 26310301}),
            // Svetloledovka.
            anchored(133708028, 28009, 8859.540, 237.464, 6846.076,
                    new int[] {28010, 28012, 28013, 28014, 28015, 28016},
                    new int[] {25131201, 25131001, 25131601}, new int[] {25131001, 25131401, 25131601}),
            anchored(133708029, 29009, 8710.739, 235.244, 6882.439,
                    new int[] {29010, 29011, 29012}, new int[] {25132801, 25132801}, new int[] {25133601}),
            anchored(133708031, 31009, 8676.778, 271.652, 6749.383,
                    new int[] {31010, 31011, 31012}, new int[] {25135001, 25135001}, new int[] {25135101}),
            // Rankova Zorya. The first location already has its worktop transform in Lua.
            imported(133708033, 33009, new int[] {33010, 33011, 33012},
                    new int[] {25138001, 25138001}, new int[] {25137001}),
            anchored(133708032, 32009, 8488.339, 214.248, 8028.114,
                    new int[] {32010, 32011, 32012}, new int[] {26310201, 26310201}, new int[] {26310401}),
            anchored(133708034, 34009, 8366.760, 217.489, 8095.081,
                    new int[] {34010, 34011, 34012, 34013},
                    new int[] {26310301, 26310301}, new int[] {26310101, 26310101}));

    private RecoveredBlossomCamps() {}

    private static Map.Entry<Integer, Camp> imported(
            int group, int reward, int[] configs, int[]... waves) {
        return Map.entry(group, new Camp(reward, configs, null, waves));
    }

    private static Map.Entry<Integer, Camp> anchored(
            int group, int reward, double x, double y, double z, int[] configs, int[]... waves) {
        return Map.entry(group, new Camp(reward, configs, new Anchor(x, y, z), waves));
    }

    private static Map.Entry<Integer, Camp> onTerrain(
            int group, int reward, Anchor anchor, List<Anchor> spawnPoints, int[] configs, int[]... waves) {
        return Map.entry(group, new Camp(reward, configs, anchor, waves, spawnPoints));
    }

    static Camp get(int groupId) {
        return CAMPS.get(groupId);
    }

    static boolean hasAnchor(int groupId) {
        var camp = get(groupId);
        return camp != null && camp.anchor() != null;
    }
}
