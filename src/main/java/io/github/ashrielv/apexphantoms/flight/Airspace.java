package io.github.ashrielv.apexphantoms.flight;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Looks for room to fly in. Never loads chunks: unloaded space counts as blocked. */
public final class Airspace {
    private static final double[] CONES = {20, 40, 65, 90, 125};
    private static final int SPOKES = 8;

    private final Entity flyer;

    public Airspace(Entity flyer) {
        this.flyer = flyer;
    }

    private Level level() {
        return this.flyer.level();
    }

    /** Whether every chunk between the two points is there. Looking into missing ones would generate them on the spot. */
    public boolean loaded(Vec3 from, Vec3 to) {
        return this.level().hasChunksAt(Mth.floor(Math.min(from.x, to.x)) - 1, Mth.floor(Math.min(from.z, to.z)) - 1,
                Mth.floor(Math.max(from.x, to.x)) + 1, Mth.floor(Math.max(from.z, to.z)) + 1);
    }

    private boolean ray(Vec3 from, Vec3 to) {
        return this.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this.flyer)).getType() == HitResult.Type.MISS;
    }

    /** Whether the whole body fits along the line, not just its middle. */
    public boolean clear(Vec3 from, Vec3 to) {
        if (!this.loaded(from, to)) return false;
        if (!this.ray(from, to)) return false;
        Vec3 along = Vectors.normalizeOr(to.subtract(from), Vectors.UP);
        Vec3 over = Vectors.perpendicular(along, Vectors.UP).scale(this.flyer.getBbHeight() * 0.5 + 0.1);
        Vec3 side = along.cross(over).normalize().scale(this.flyer.getBbWidth() * 0.5 + 0.1);
        return this.ray(from.add(side), to.add(side)) && this.ray(from.subtract(side), to.subtract(side))
                && this.ray(from.add(over), to.add(over)) && this.ray(from.subtract(over), to.subtract(over));
    }

    public boolean clear(Vec3 from, Vec3 direction, double distance) {
        return this.clear(from, from.add(direction.scale(distance)));
    }

    /** The clear direction closest to the wanted one. Straight up if there is none. */
    public Vec3 openDirection(Vec3 from, Vec3 wanted, double distance) {
        if (this.clear(from, wanted, distance)) return wanted;
        Vec3 side = Vectors.perpendicular(wanted, Vectors.UP);
        for (double cone : CONES) {
            Vec3 tilted = Vectors.rotate(wanted, wanted.cross(side).normalize(), Math.toRadians(cone));
            Vec3 best = null;
            for (int i = 0; i < SPOKES; i++) {
                Vec3 candidate = Vectors.rotate(tilted, wanted, i * Math.PI * 2 / SPOKES);
                if ((best == null || candidate.y > best.y) && this.clear(from, candidate, distance)) best = candidate;
            }
            if (best != null) return best;
        }
        return Vectors.UP;
    }

    /** Raises a point that sits in or just above uneven ground. Null if it is buried too deep. */
    public Vec3 aboveGround(Vec3 point, double clearance) {
        Vec3 top = point.add(0, 4, 0);
        if (!this.loaded(point, top)) return null;
        if (!this.level().getBlockState(BlockPos.containing(top)).getCollisionShape(this.level(), BlockPos.containing(top)).isEmpty()) return null;
        BlockHitResult ground = this.level().clip(new ClipContext(top, point.subtract(0, clearance, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this.flyer));
        return ground.getType() == HitResult.Type.MISS ? point : new Vec3(point.x, Math.max(point.y, ground.getLocation().y + clearance), point.z);
    }

    /** Whether a dive along this curve reaches the target. */
    public boolean clear(DiveCurve curve, Vec3 target) {
        int samples = 14;
        Vec3 from = curve.point(target, 0);
        for (int i = 1; i <= samples; i++) {
            // Evenly spaced progress would leave the steep part of either curve with one long segment.
            double t = (double) i / samples;
            double progress = switch (curve.shape()) {
                case LOW_PASS -> t * t;
                case PLUNGE -> 1 - (1 - t) * (1 - t);
                case STRAIGHT -> t;
            };
            Vec3 to = curve.point(target, progress);
            if (curve.shape() == DiveCurve.Shape.LOW_PASS) to = this.aboveGround(to, 0.8);
            if (to == null || !this.clear(from, to)) return false;
            from = to;
        }
        return true;
    }
}
