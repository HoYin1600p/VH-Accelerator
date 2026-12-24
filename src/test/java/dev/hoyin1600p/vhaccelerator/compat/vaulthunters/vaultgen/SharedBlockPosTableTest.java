package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class SharedBlockPosTableTest {
    @Test
    void everyPositionInsideTheCubeIsCorrectAndShared() {
        for (int x = 0; x < SharedBlockPosTable.SIZE; x++) {
            for (int y = 0; y < SharedBlockPosTable.SIZE; y++) {
                for (int z = 0; z < SharedBlockPosTable.SIZE; z++) {
                    BlockPos pos = SharedBlockPosTable.get(x, y, z);
                    assertEquals(x, pos.getX());
                    assertEquals(y, pos.getY());
                    assertEquals(z, pos.getZ());
                    assertSame(pos, SharedBlockPosTable.get(x, y, z));
                }
            }
        }
    }

    @Test
    void positionsOutsideTheCubeAreCorrectAndNotShared() {
        int[][] outside = {
                {-1, 0, 0}, {0, -1, 0}, {0, 0, -1},
                {48, 0, 0}, {0, 48, 0}, {0, 0, 48},
                {Integer.MIN_VALUE, 5, Integer.MAX_VALUE}
        };
        for (int[] at : outside) {
            BlockPos pos = SharedBlockPosTable.get(at[0], at[1], at[2]);
            assertEquals(new BlockPos(at[0], at[1], at[2]), pos);
            assertNotSame(pos, SharedBlockPosTable.get(at[0], at[1], at[2]));
        }
    }
}
