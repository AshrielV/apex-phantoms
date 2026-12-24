package apexphantomstest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** A dark, lumpy stone cavern with pillars and ledges, 41 blocks across and about 15 high, standing on the ground. */
final class Cave {
    static final int REACH = 20, HEIGHT = 15, ROOF = 4;

    private Cave() {
    }

    /** @param floor the block the middle of the cave's floor replaces */
    static List<BlockPos> carve(ServerLevel level, BlockPos floor) {
        RandomSource random = RandomSource.create(7);
        BlockState[] rock = {Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(), Blocks.TUFF.defaultBlockState()};
        List<BlockPos> placed = new ArrayList<>();
        int edge = REACH + 3;
        for (int x = -edge; x <= edge; x++) {
            for (int z = -edge; z <= edge; z++) {
                double lump = Math.sin(x * 0.55) + Math.cos(z * 0.47) + Math.sin((x + z) * 0.31);
                double wall = Math.hypot(x, z) - REACH - lump * 0.8;
                int ground = Math.hypot(x, z) < 7 ? 0 : Math.max(0, (int) Math.round(lump * 0.6));
                int ceiling = HEIGHT - (int) Math.round(Math.abs(lump)) - (Math.hypot(x, z) > 13 ? 3 : 0);
                boolean pillar = Math.hypot(x - 9, z - 4) < 1.8 || Math.hypot(x + 8, z + 9) < 2.2 || Math.hypot(x + 4, z - 12) < 1.5;
                for (int y = -1; y < HEIGHT + ROOF; y++) {
                    boolean open = wall < 0 && !pillar && y >= ground && y < ceiling;
                    boolean ledge = y == 6 && x > 10 && z < -2 || y == 9 && x < -11 && z > 0;
                    if (open && !ledge) continue;
                    BlockPos pos = floor.offset(x, y, z);
                    level.setBlock(pos, rock[random.nextInt(rock.length)], Block.UPDATE_CLIENTS);
                    placed.add(pos);
                }
            }
        }
        return placed;
    }
}
