package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import net.minecraft.core.BlockPos;

/**
 * Shared immutable positions for the 48x48x48 origin cube that template tiles mostly fall in,
 * so loaded templates do not each hold their own copies.
 */
public final class SharedBlockPosTable {
    static final int SIZE = 48;

    private SharedBlockPosTable() {
    }

    /** A shared instance inside the cube, otherwise a new one. */
    public static BlockPos get(int x, int y, int z) {
        if (x >= 0 && x < SIZE && y >= 0 && y < SIZE && z >= 0 && z < SIZE) {
            return Holder.TABLE[(y * SIZE + x) * SIZE + z];
        }
        return new BlockPos(x, y, z);
    }

    /** Class initialization builds the table on first use and publishes it safely to all threads. */
    private static final class Holder {
        static final BlockPos[] TABLE = build();

        private static BlockPos[] build() {
            BlockPos[] table = new BlockPos[SIZE * SIZE * SIZE];
            int index = 0;
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    for (int z = 0; z < SIZE; z++) {
                        table[index++] = new BlockPos(x, y, z);
                    }
                }
            }
            return table;
        }
    }
}
