package io.github.ashrielv.apexphantoms.flight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Small vector helpers. Directions are unit vectors, angles are in radians. */
public final class Vectors {
    public static final Vec3 UP = new Vec3(0, 1, 0);

    private Vectors() {
    }

    public static double angle(Vec3 a, Vec3 b) {
        return Math.atan2(a.cross(b).length(), a.dot(b));
    }

    public static Vec3 normalizeOr(Vec3 v, Vec3 fallback) {
        double length = v.length();
        return length < 1.0E-5 ? fallback : v.scale(1.0 / length);
    }

    /** The part of {@code v} at right angles to {@code axis}. */
    public static Vec3 reject(Vec3 v, Vec3 axis) {
        return v.subtract(axis.scale(v.dot(axis)));
    }

    /** Some unit vector at right angles to {@code axis}, as close to {@code hint} as possible. */
    public static Vec3 perpendicular(Vec3 axis, Vec3 hint) {
        Vec3 side = reject(hint, axis);
        if (side.lengthSqr() < 1.0E-6) side = reject(Math.abs(axis.y) < 0.9 ? UP : new Vec3(1, 0, 0), axis);
        return side.normalize();
    }

    /** Turns {@code from} towards {@code to} by at most {@code maxAngle}. With exactly opposite directions it turns through {@code via}. */
    public static Vec3 turn(Vec3 from, Vec3 to, double maxAngle, Vec3 via) {
        double angle = angle(from, to);
        if (angle <= maxAngle) return to;
        Vec3 side = perpendicular(from, angle > Math.PI - 0.01 ? via : to);
        return from.scale(Math.cos(maxAngle)).add(side.scale(Math.sin(maxAngle))).normalize();
    }

    /** Rotates {@code v} around the unit vector {@code axis}. */
    public static Vec3 rotate(Vec3 v, Vec3 axis, double angle) {
        double cos = Math.cos(angle), sin = Math.sin(angle);
        return v.scale(cos).add(axis.cross(v).scale(sin)).add(axis.scale(axis.dot(v) * (1 - cos)));
    }

    public static float yRot(Vec3 direction) {
        return (float) (Mth.atan2(-direction.x, direction.z) * Mth.RAD_TO_DEG);
    }

    public static float xRot(Vec3 direction) {
        return (float) (-Mth.atan2(direction.y, direction.horizontalDistance()) * Mth.RAD_TO_DEG);
    }
}
