package io.github.ashrielv.apexphantoms.phathom;

import io.github.ashrielv.apexphantoms.flight.Airspace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Finds floors, walls and ceilings to leap to by looking around, the way the phathom itself would. */
final class Perches {
    private static final double RANGE = 26;
    private static final double SHORTEST = 3;
    private static final double GAP = 0.02;
    private static final int LOOKS = 44;
    private static final int TRIES = 7;

    interface Judge {
        /** Higher is better. Negative infinity rules a place out. */
        double score(Vec3 position, Direction surface);
    }

    private record Perch(Vec3 position, Direction surface, double score) {
    }

    private final Phathom phathom;
    private final Airspace airspace;

    Perches(Phathom phathom) {
        this.phathom = phathom;
        this.airspace = new Airspace(phathom);
    }

    /** @param around a second place to look around from, usually the prey's eyes */
    @Nullable
    Leap find(@Nullable Vec3 around, Judge judge) {
        RandomSource random = this.phathom.getRandom();
        List<Perch> perches = new ArrayList<>();
        for (int i = 0; i < LOOKS; i++) {
            Vec3 from = around != null && i % 2 == 0 ? around : this.phathom.center();
            Vec3 direction = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize();
            Perch perch = this.look(from, from.add(direction.scale(RANGE)), judge);
            if (perch != null) perches.add(perch);
        }
        perches.sort(Comparator.comparingDouble(Perch::score).reversed());
        for (Perch perch : perches.subList(0, Math.min(TRIES, perches.size()))) {
            Leap leap = Leap.plan(this.phathom, perch.position, perch.surface);
            if (leap != null) return leap;
        }
        return null;
    }

    @Nullable
    private Perch look(Vec3 from, Vec3 to, Judge judge) {
        if (!this.airspace.loaded(from, to)) return null;
        Level level = this.phathom.level();
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.phathom));
        if (hit.getType() == HitResult.Type.MISS || hit.isInside()) return null;
        BlockPos block = hit.getBlockPos();
        if (!level.getBlockState(block).isFaceSturdy(level, block, hit.getDirection())) return null;

        Direction surface = hit.getDirection().getOpposite();
        double height = this.phathom.getBbHeight(), half = this.phathom.getBbWidth() * 0.5;
        Vec3 at = hit.getLocation();
        Vec3 position = switch (surface) {
            case DOWN -> at;
            case UP -> at.subtract(0, height + GAP, 0);
            default -> at.subtract(Vec3.atLowerCornerOf(surface.getNormal()).scale(half + GAP)).subtract(0, height * 0.5, 0);
        };
        if (position.distanceTo(this.phathom.position()) < SHORTEST) return null;
        AABB box = this.phathom.getDimensions(this.phathom.getPose()).makeBoundingBox(position);
        if (!level.noCollision(this.phathom, box.deflate(0.001)) || level.containsAnyLiquid(box)) return null;
        double score = judge.score(position, surface);
        return score == Double.NEGATIVE_INFINITY ? null : new Perch(position, surface, score);
    }

    /** Whether one point can be seen from the other. */
    boolean sees(Vec3 from, Vec3 to) {
        return this.airspace.loaded(from, to)
                && this.phathom.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.phathom)).getType() == HitResult.Type.MISS;
    }
}
