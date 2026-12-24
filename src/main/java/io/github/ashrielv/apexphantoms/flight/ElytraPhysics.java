package io.github.ashrielv.apexphantoms.flight;

import net.minecraft.world.phys.Vec3;

/** One tick of vanilla elytra flight, as in LivingEntity#travel, with the drag left open. */
public final class ElytraPhysics {
    public static final double GRAVITY = 0.08;
    public static final double PLAYER_DRAG = 0.99;
    public static final double PLAYER_VERTICAL_DRAG = 0.98;

    private ElytraPhysics() {
    }

    public static Vec3 playerStep(Vec3 velocity, Vec3 look, double gravity) {
        return step(velocity, look, gravity, PLAYER_DRAG, PLAYER_VERTICAL_DRAG);
    }

    /** @param look unit vector the flyer is pointing along */
    public static Vec3 step(Vec3 velocity, Vec3 look, double gravity, double drag, double verticalDrag) {
        double lookRun = look.horizontalDistance();
        double run = velocity.horizontalDistance();
        double lift = lookRun * lookRun; // cos² of the pitch
        double x = velocity.x, y = velocity.y + gravity * (-1.0 + lift * 0.75), z = velocity.z;
        if (lookRun > 1.0E-6) {
            double lx = look.x / lookRun, lz = look.z / lookRun;
            if (y < 0.0) { // falling turns into forward speed
                double gain = y * -0.1 * lift;
                x += lx * gain;
                y += gain;
                z += lz * gain;
            }
            if (look.y > 0.0) { // forward speed turns into height
                double gain = run * look.y * 0.04;
                x -= lx * gain;
                y += gain * 3.2;
                z -= lz * gain;
            }
            x += (lx * run - x) * 0.1;
            z += (lz * run - z) * 0.1;
        }
        return new Vec3(x * drag, y * verticalDrag, z * drag);
    }
}
