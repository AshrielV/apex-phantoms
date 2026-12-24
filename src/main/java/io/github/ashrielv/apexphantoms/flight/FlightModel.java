package io.github.ashrielv.apexphantoms.flight;

import io.github.ashrielv.apexphantoms.Config;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * Flies a phantom: elytra physics with less drag and stronger wings.
 * The attitude is a nose direction and an up direction, never angles, so loops, rolls and vertical dives need no limits.
 */
public final class FlightModel {
    private static final double DRAG = 0.995;
    private static final double VERTICAL_DRAG = 0.99;
    private static final double STALL_SPEED = 0.4;
    /** Flapping keeps a phantom aloft but cannot make it fast. Speed comes from diving and shrieking. */
    private static final double FLAP_POWER = 0.035;
    public static final double CRUISE_SPEED = 0.75;

    /** How long the push of a boost can be spread out to hold a speed. */
    private static final int SUSTAIN_TICKS = 70;
    private static final double SUSTAIN_POWER = 0.03;

    /**
     * What the pilot wants this tick.
     *
     * @param turnRate in radians per tick
     * @param brake    share of speed to shed
     * @param hold     speed to keep up for as long as the last boost carries
     */
    public record Controls(Vec3 heading, double turnRate, boolean flap, double brake, double hold, boolean aerobatic) {
    }

    private Vec3 forward;
    private Vec3 up;
    private Vec3 pull = Vec3.ZERO;
    private double boostSpeed;
    private int boostTicks;
    private int sustainTicks;

    public FlightModel(Vec3 forward) {
        this.forward = forward;
        this.up = Vectors.perpendicular(forward, Vectors.UP);
    }

    public Vec3 forward() {
        return this.forward;
    }

    public Vec3 up() {
        return this.up;
    }

    public void boost(double speed, int ticks) {
        this.boostSpeed = Math.min(speed, Config.maxGlideSpeed());
        this.boostTicks = ticks;
        this.sustainTicks = SUSTAIN_TICKS;
    }

    public boolean boosting() {
        return this.boostTicks > 0;
    }

    /** Turns the nose and returns the new velocity. */
    public Vec3 step(Vec3 velocity, Controls controls, double gravity) {
        Vec3 before = this.forward;
        this.forward = Vectors.turn(before, controls.heading, controls.turnRate, this.up);
        this.roll(this.forward.subtract(before), velocity.length(), controls.aerobatic);

        Vec3 v = ElytraPhysics.step(velocity, this.forward, gravity, DRAG, VERTICAL_DRAG);

        // Wings redirect the flight path along the nose. They lose their grip as the phantom slows down.
        double speed = v.length();
        if (speed > 1.0E-4) {
            double grip = Math.max(controls.turnRate, 0.12) * 1.3 * Math.min(1.0, speed / STALL_SPEED);
            Vec3 path = v.scale(1.0 / speed);
            Vec3 turned = Vectors.turn(path, this.forward, grip, this.up);
            v = turned.scale(speed * (1.0 - 0.1 * Vectors.angle(path, turned)));
        }

        double along = v.dot(this.forward);
        if (controls.flap && along < CRUISE_SPEED) v = v.add(this.forward.scale(Math.min(FLAP_POWER, CRUISE_SPEED - along)));
        if (this.boostTicks > 0) {
            this.boostTicks--;
            if (along < this.boostSpeed) v = v.add(this.forward.scale(this.boostSpeed).subtract(v).scale(0.35));
        }
        if (this.sustainTicks > 0) {
            this.sustainTicks--;
            if (along < controls.hold) v = v.add(this.forward.scale(Math.min(SUSTAIN_POWER, controls.hold - along)));
        }
        v = v.scale(1.0 - controls.brake);
        double limit = Config.maxGlideSpeed();
        return v.length() > limit ? v.normalize().scale(limit) : v;
    }

    /** Rolls so that the wings lift the way the phantom is turning, like a bird or a plane would. */
    private void roll(Vec3 turn, double speed, boolean aerobatic) {
        // Small nose-down corrections must not flip a cruising phantom on its back.
        Vec3 wanted = aerobatic || turn.y > 0 ? turn : turn.multiply(1, 0.2, 1);
        this.pull = this.pull.lerp(wanted.scale(speed * 2.5), 0.35);
        this.up = Vectors.perpendicular(this.forward, this.up);
        Vec3 lift = Vectors.reject(Vectors.UP.scale(ElytraPhysics.GRAVITY).add(this.pull), this.forward);
        double strength = lift.length();
        if (strength < 1.0E-3) return; // straight up or down: keep the current roll
        Vec3 target = lift.scale(1.0 / strength);
        double angle = Vectors.angle(this.up, target);
        double rate = Math.min(angle * 0.35, Math.toRadians(aerobatic ? 28 : 9)) * Math.min(1.0, strength / 0.04);
        Vec3 right = this.forward.cross(this.up);
        double direction = Math.signum(target.dot(right));
        this.up = Vectors.rotate(this.up, this.forward, rate * (direction == 0 ? 1 : direction)).normalize();
    }

    /** Renderer convention: -Z is the nose, +Y is up, +X is the right wing. */
    public static Quaternionf orientation(Vec3 forward, Vec3 up) {
        Vec3 right = forward.cross(up);
        return new Matrix3f(right.toVector3f(), up.toVector3f(), forward.scale(-1).toVector3f()).getNormalizedRotation(new Quaternionf());
    }
}
