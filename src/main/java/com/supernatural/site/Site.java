package com.supernatural.site;

import net.minecraft.util.math.BlockPos;

/**
 * Креслення кладовищ і будинків. Координати місцеві: y = 0 — земля або підлога, вхід дивиться на +z.
 * min/max — межі файлу data/supernatural/structure/<id>.nbt. Для кладовища hatch не потрібен, а bell — дзвін на брамі.
 */
public enum Site {
    CEMETERY_1("cemetery_1", p(-2, -3, -2), p(12, 7, 12), new BlockPos[]{p(2, -2, 2)}, p(8, 1, 3), p(5, 4, 9)),
    CEMETERY_2("cemetery_2", p(-2, -3, -2), p(16, 7, 13), new BlockPos[]{p(3, -2, 3), p(11, -2, 1)}, p(11, 1, 6), p(7, 4, 10)),
    CEMETERY_3("cemetery_3", p(-2, -15, -2), p(18, 8, 18), new BlockPos[]{p(3, -2, 3), p(13, -2, 2), p(13, -2, 7)}, p(11, 1, 11), p(8, 4, 15)),
    HOUSE_1("house_1", p(-4, -5, -4), p(17, 16, 15), p(12, 0, 9), p(5, -4, 7), p(9, 0, 6), p(11, -4, 3), p(1, -4, 7), p(4, 1, 7), p(6, 1, 9)),
    HOUSE_2("house_2", p(-4, -5, -4), p(13, 14, 13), p(8, 0, 7), p(2, -4, 5), p(6, 0, 3), p(7, -4, 6), p(4, -4, 6), p(5, 1, 1), p(4, 1, 7)),
    HOUSE_3("house_3", p(-4, -5, -4), p(18, 14, 14), p(9, 0, 7), p(7, -4, 5), p(4, 0, 4), p(8, -4, 1), p(1, -4, 6), p(2, 1, 1), p(6, 1, 7));

    /** Кладовище на 3 могили: доріжка перед склепом, під якою яма (x = 8 ± 1, z = 5..7). */
    public static final int PIT_X = 8, PIT_Z = 6, PIT_DEPTH = 14;

    public final String id;
    public final BlockPos min, max;
    public final BlockPos[] remains;
    public final boolean house;
    // кладовище
    public final BlockPos openGrave, bell;
    // будинок: кути стін (0,0,0)–walls, люк, скриня й бочка в підвалі, нотний блок, двері
    public final BlockPos walls, hatch, chest, barrel, music, door;

    Site(String id, BlockPos min, BlockPos max, BlockPos[] remains, BlockPos openGrave, BlockPos bell) {
        this.id = id;
        this.min = min;
        this.max = max;
        this.remains = remains;
        this.house = false;
        this.openGrave = openGrave;
        this.bell = bell;
        this.walls = this.hatch = this.chest = this.barrel = this.music = this.door = null;
    }

    Site(String id, BlockPos min, BlockPos max, BlockPos walls, BlockPos remains, BlockPos hatch, BlockPos chest,
         BlockPos barrel, BlockPos music, BlockPos door) {
        this.id = id;
        this.min = min;
        this.max = max;
        this.remains = new BlockPos[]{remains};
        this.house = true;
        this.openGrave = this.bell = null;
        this.walls = walls;
        this.hatch = hatch;
        this.chest = chest;
        this.barrel = barrel;
        this.music = music;
        this.door = door;
    }

    private static BlockPos p(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    /** Три варіанти кладовища або три варіанти будинку. */
    public static Site variant(boolean house, int n) {
        return values()[(house ? 3 : 0) + n];
    }

    public static Site byId(String id) {
        for (Site s : values()) if (s.id.equals(id)) return s;
        return CEMETERY_1;
    }
}