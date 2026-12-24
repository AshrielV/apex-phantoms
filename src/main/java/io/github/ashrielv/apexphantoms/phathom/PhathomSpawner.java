package io.github.ashrielv.apexphantoms.phathom;

import io.github.ashrielv.apexphantoms.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerSpawnPhantomsEvent;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

/** Vanilla's phantom spawner for players who are underground. The timer, the hours, the odds, the insomnia and the group size are the same. */
public final class PhathomSpawner implements CustomSpawner {
    private static final int INSOMNIA = 72000;
    private static final int NEAREST = 12;
    private static final int WIDTH = 30, HEIGHT = 20;
    private static final int LARGEST_SEARCH = 12000;
    private static final double CROWD_RANGE = 64;

    private int nextTick;

    @Override
    public int tick(ServerLevel level, boolean spawnEnemies, boolean spawnFriendlies) {
        if (!spawnEnemies || !Config.phathoms() || !level.getGameRules().getBoolean(GameRules.RULE_DOINSOMNIA)) return 0;
        if (--this.nextTick > 0) return 0;
        this.nextTick += (60 + level.random.nextInt(60)) * 20;
        if (Config.phathomsOnlyAtNight() && level.getSkyDarken() < 5 && level.dimensionType().hasSkyLight()) return 0;
        int spawned = 0;
        for (ServerPlayer player : level.players()) spawned += haunt(level, player);
        return spawned;
    }

    /** One roll of the dice for one player. Returns how many phathoms came. */
    public static int haunt(ServerLevel level, ServerPlayer player) {
        if (player.isSpectator() || !underground(level, player.blockPosition())) return 0;
        RandomSource random = level.random;
        PlayerSpawnPhantomsEvent event = EventHooks.firePlayerSpawnPhantoms(player, level, player.blockPosition());
        if (event.getResult() == PlayerSpawnPhantomsEvent.Result.DENY) return 0;
        boolean certain = event.getResult() == PlayerSpawnPhantomsEvent.Result.ALLOW;
        DifficultyInstance difficulty = level.getCurrentDifficultyAt(player.blockPosition());
        if (!certain && !difficulty.isHarderThan(random.nextFloat() * 3)) return 0;
        int awake = Mth.clamp(player.getStats().getValue(Stats.CUSTOM.get(Stats.TIME_SINCE_REST)), 1, Integer.MAX_VALUE);
        if (!certain && random.nextInt(awake) < INSOMNIA) return 0;

        int count = event.getPhantomsToSpawn(), most = Config.mostPhathoms();
        if (most > 0) count = Math.min(count, most - level.getEntitiesOfClass(Phathom.class, player.getBoundingBox().inflate(CROWD_RANGE)).size());
        if (count <= 0) return 0;
        BlockPos place = findPlace(level, player);
        if (place == null) return 0;
        SpawnGroupData group = null;
        for (int i = 0; i < count; i++) {
            Phathom phathom = PhathomContent.PHATHOM.get().create(level);
            if (phathom == null) continue;
            phathom.moveTo(place, random.nextFloat() * 360, 0);
            group = EventHooks.finalizeMobSpawn(phathom, level, difficulty, MobSpawnType.NATURAL, group);
            phathom.setTarget(player.isCreative() ? null : player);
            level.addFreshEntityWithPassengers(phathom);
        }
        return count;
    }

    /** No daylight, and enough rock overhead that this is not just a cellar. */
    public static boolean underground(ServerLevel level, BlockPos pos) {
        return level.getBrightness(LightLayer.SKY, pos) == 0
                && level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) - pos.getY() >= Config.phathomDepth();
    }

    /** Follows the open air outwards from the player, so whatever spawns shares a cave with them. */
    @Nullable
    private static BlockPos findPlace(ServerLevel level, ServerPlayer player) {
        BlockPos start = BlockPos.containing(player.getEyePosition());
        Queue<BlockPos> queue = new ArrayDeque<>(List.of(start));
        Set<BlockPos> seen = new HashSet<>(queue);
        List<BlockPos> places = new ArrayList<>();
        while (!queue.isEmpty() && seen.size() < LARGEST_SEARCH) {
            BlockPos pos = queue.remove();
            if (pos.distSqr(start) >= NEAREST * NEAREST && suits(level, player, pos)) places.add(pos);
            for (Direction direction : Direction.values()) {
                BlockPos next = pos.relative(direction);
                if (Math.abs(next.getX() - start.getX()) > WIDTH || Math.abs(next.getZ() - start.getZ()) > WIDTH || Math.abs(next.getY() - start.getY()) > HEIGHT) continue;
                if (!level.hasChunkAt(next) || !level.getBlockState(next).getCollisionShape(level, next).isEmpty() || !level.getFluidState(next).isEmpty()) continue;
                if (seen.add(next)) queue.add(next);
            }
        }
        return places.isEmpty() ? null : places.get(level.random.nextInt(places.size()));
    }

    private static boolean suits(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (!SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, pos, PhathomContent.PHATHOM.get())) return false;
        if (level.getBrightness(LightLayer.SKY, pos) > 0 || !Monster.isDarkEnoughToSpawn(level, pos, level.random)) return false;
        if (!level.noCollision(PhathomContent.PHATHOM.get().getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))) return false;
        Vec3 middle = Vec3.atCenterOf(pos);
        return level.clip(new ClipContext(player.getEyePosition(), middle, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS
                || middle.distanceTo(player.getEyePosition()) > 24;
    }
}
