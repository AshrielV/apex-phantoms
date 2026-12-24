package io.github.ashrielv.apexphantoms.phathom;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** A ballistic jump that is known to fit through the cave. Speeds are in blocks per tick. */
record Leap(Vec3 velocity, int ticks, Vec3 landing, Direction surface) {
    static final double GRAVITY = 0.09;
    private static final double MAX_SPEED = 1.55;
    private static final int LONGEST = 44;

    /** The flattest and fastest arc from where the phathom is to {@code landing} that does not hit anything. */
    @Nullable
    static Leap plan(Phathom phathom, Vec3 landing, Direction surface) {
        Vec3 from = phathom.position();
        Vec3 way = landing.subtract(from);
        int shortest = Math.max(4, (int) Math.ceil(way.length() / MAX_SPEED));
        for (int ticks = shortest; ticks <= Math.min(LONGEST, shortest + 26); ticks += 2) {
            Vec3 velocity = new Vec3(way.x / ticks, way.y / ticks + GRAVITY * (ticks - 1) / 2, way.z / ticks);
            if (velocity.length() > MAX_SPEED) continue;
            if (clear(phathom, from, velocity, ticks)) return new Leap(velocity, ticks, landing, surface);
        }
        return null;
    }

    private static boolean clear(Phathom phathom, Vec3 from, Vec3 velocity, int ticks) {
        AABB box = phathom.getBoundingBox().deflate(0.06);
        Vec3 moved = Vec3.ZERO;
        for (int tick = 0; tick < ticks - 1; tick++) {
            int steps = (int) Math.ceil(velocity.length() / 0.5);
            for (int step = 1; step <= steps; step++) {
                if (!phathom.level().noCollision(phathom, box.move(moved.add(velocity.scale((double) step / steps))))) return false;
            }
            moved = moved.add(velocity);
            velocity = velocity.add(0, -GRAVITY, 0);
        }
        return true;
    }
}
