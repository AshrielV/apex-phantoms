package io.github.ashrielv.apexphantoms.flight;

import net.minecraft.world.phys.Vec3;

/** A path from where a dive began to a target that may keep moving. Progress runs from 0 to 1 over the ground distance. */
public final class DiveCurve {
    public enum Shape {
        /** Exponential: drops at once, then skims along the ground. */
        LOW_PASS {
            @Override
            double height(double progress) {
                return (Math.exp(-LOW * progress) - Math.exp(-LOW)) / (1 - Math.exp(-LOW));
            }
        },
        /** Logarithmic: stays high until almost overhead, then plunges. */
        PLUNGE {
            @Override
            double height(double progress) {
                return Math.log(1 + PLUNGING * (1 - progress)) / Math.log(1 + PLUNGING);
            }
        },
        /** For when neither curve has room. */
        STRAIGHT {
            @Override
            double height(double progress) {
                return 1 - progress;
            }
        };

        private static final double LOW = 5.5;
        private static final double PLUNGING = 60;

        /** Share of the starting height left at this progress. */
        abstract double height(double progress);
    }

    private final Shape shape;
    private final Vec3 start;
    private double progress;

    public DiveCurve(Shape shape, Vec3 start) {
        this.shape = shape;
        this.start = start;
    }

    public Shape shape() {
        return this.shape;
    }

    public double progress() {
        return this.progress;
    }

    public Vec3 point(Vec3 target, double at) {
        return new Vec3(this.start.x + (target.x - this.start.x) * at,
                target.y + (this.start.y - target.y) * this.shape.height(at),
                this.start.z + (target.z - this.start.z) * at);
    }

    /** Moves the progress on to the position and returns the point {@code distance} further along the curve. */
    public Vec3 aim(Vec3 position, Vec3 target, double distance) {
        double runX = target.x - this.start.x, runZ = target.z - this.start.z;
        double run = runX * runX + runZ * runZ;
        double covered = run < 1.0E-4 ? 1 : ((position.x - this.start.x) * runX + (position.z - this.start.z) * runZ) / run;
        this.progress = Math.min(1, Math.max(this.progress, covered));
        Vec3 at = this.point(target, this.progress);
        double left = distance;
        for (double p = this.progress; p < 1; ) {
            p = Math.min(1, p + 0.004);
            Vec3 next = this.point(target, p);
            left -= next.distanceTo(at);
            at = next;
            if (left <= 0) break;
        }
        return at;
    }
}
