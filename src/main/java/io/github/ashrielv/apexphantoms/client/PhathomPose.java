package io.github.ashrielv.apexphantoms.client;

import io.github.ashrielv.apexphantoms.flight.FlightModel;
import io.github.ashrielv.apexphantoms.flight.Vectors;
import io.github.ashrielv.apexphantoms.phathom.Phathom;
import io.github.ashrielv.apexphantoms.phathom.Phathom.Action;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Animates one phathom without keyframes. The body turns to face away from whatever it stands on, and every foot keeps its hold on the
 * world until the body has moved too far, then steps. Distances are in blocks. In the body's own space -Z is the nose, +Y up and +X right,
 * and the origin is the middle of its hitbox.
 */
public final class PhathomPose {
    public static final int FEET = 4;
    /** How far below the middle of the hitbox the ground is. */
    public static final float GROUND = 0.45F;
    /** Where the feet rest: front left, front right, back left, back right. */
    private static final Vector3f[] REST = {
            new Vector3f(-0.76F, -GROUND, -0.66F), new Vector3f(0.76F, -GROUND, -0.66F),
            new Vector3f(-0.76F, -GROUND, 0.68F), new Vector3f(0.76F, -GROUND, 0.68F)};
    private static final float STRIDE = 0.3F;
    private static final float LIFT = 0.22F;
    /** Half the thickness of a leg and a bit, so that it lies on the ground and not in it. */
    private static final float SOLE = 0.6F / 16;

    private static final class Foot {
        /** In the world while standing, in body space while flying. */
        private Vec3 at = Vec3.ZERO, last = Vec3.ZERO;
        private Vec3 from = Vec3.ZERO, to = Vec3.ZERO;
        private int step, length;

        private boolean stepping() {
            return this.length > 0;
        }

        private void put(Vec3 place) {
            this.at = place;
            this.last = place;
            this.length = 0;
        }
    }

    private final Foot[] feet = {new Foot(), new Foot(), new Foot(), new Foot()};
    private boolean started;
    private boolean flying;
    private Action lastAction = Action.NONE;

    private Quaternionf body = new Quaternionf(), lastBody = new Quaternionf();
    /** How far over itself it has rolled in a backflip, in radians. */
    private float flip, lastFlip;
    /** One third of the way from the body's attitude to the head's, for each half of the neck. */
    private Quaternionf bend = new Quaternionf(), lastBend = new Quaternionf();
    /** How far the body has sunk towards its feet, in pixels. */
    private float sink, lastSink, sinkSpeed;
    private float stretch, lastStretch;
    private float tailYaw, lastTailYaw, tailPitch, lastTailPitch;
    private Vec3 takeOff = Vectors.UP;
    /** Away from what it stands on. */
    private Vec3 ground = Vectors.UP;
    private int side;

    public void tick(Phathom phathom) {
        Vec3 center = phathom.center();
        Vec3 velocity = phathom.position().subtract(phathom.xo, phathom.yo, phathom.zo);
        Action action = phathom.action();
        float progress = phathom.actionLength() == 0 ? 1 : Mth.clamp((float) phathom.actionTicks() / phathom.actionLength(), 0, 1);
        this.lastBody = new Quaternionf(this.body);
        this.lastFlip = this.flip;
        this.lastBend = new Quaternionf(this.bend);
        this.lastSink = this.sink;
        this.lastStretch = this.stretch;
        this.lastTailYaw = this.tailYaw;
        this.lastTailPitch = this.tailPitch;

        boolean air = action.flying() && phathom.isAlive();
        if (air && !this.lastAction.flying()) this.takeOff = new Vec3(this.body.transform(new Vector3f(0, 1, 0)));
        if (action == Action.SWIPE && this.lastAction != Action.SWIPE) this.side ^= 1;

        Quaternionf wanted = this.attitude(phathom, velocity, action, progress, air);
        if (!this.started) {
            this.body = wanted;
            this.lastBody = new Quaternionf(wanted);
        }
        Quaternionf before = new Quaternionf(this.body);
        this.body.slerp(wanted, air ? 0.45F : 0.35F).normalize();
        this.flip = action == Action.FLIP && air ? Mth.TWO_PI * ease(Math.min(1, progress * 1.15F)) : 0;
        // A full turn is no turn, so there is nothing to undo when it lands.
        if (this.flip == 0) this.lastFlip = 0;

        this.settle(action, progress, air);
        this.step(phathom, center, velocity, action, air, progress);
        this.neck(phathom);
        this.tail(before, air);
        this.lastAction = action;
        this.started = true;
    }

    // ---- The body

    private Quaternionf attitude(Phathom phathom, Vec3 velocity, Action action, float progress, boolean air) {
        Vec3 up, forward;
        if (air) {
            // It leaves one surface back first and meets the next one claws first.
            Vec3 landing = away(phathom.landing());
            Vec3 along = Vectors.normalizeOr(velocity, this.nose());
            up = Vectors.perpendicular(along, mix(this.takeOff, landing, ease(Mth.clamp((progress - 0.25F) / 0.45F, 0, 1)), along));
            float arrive = ease(Mth.clamp((progress - 0.6F) / 0.4F, 0, 1));
            if (action == Action.FLIP) along = Vectors.perpendicular(up, bodyFacing(phathom));
            forward = along;
            if (arrive > 0) {
                up = mix(up, landing, arrive, along);
                forward = Vectors.perpendicular(up, landing.y > 0.5 ? new Vec3(along.x, 0, along.z) : hangingForward(phathom, landing, along));
            }
        } else {
            up = away(phathom.surface());
            forward = up.y > 0.5 ? bodyFacing(phathom) : Vectors.perpendicular(up, hangingForward(phathom, up, bodyFacing(phathom)));
        }
        float lean = switch (action) {
            case CROUCH -> -6 * progress;
            case SWIPE -> progress < 0.35F ? 14 * progress / 0.35F : Mth.lerp((progress - 0.35F) / 0.65F, -10, 0);
            case SHRIEK -> progress < 0.5F ? 16 * ease(progress * 2) : progress < 0.75F ? -12 : -12 * (1 - progress) * 4;
            default -> 0;
        };
        return FlightModel.orientation(forward, Vectors.perpendicular(forward, up)).rotateX(lean * Mth.DEG_TO_RAD);
    }

    private static float ease(float progress) {
        return progress * progress * (3 - 2 * progress);
    }

    private static Vec3 away(Direction surface) {
        return Vec3.atLowerCornerOf(surface.getOpposite().getNormal());
    }

    private static Vec3 bodyFacing(Phathom phathom) {
        return Vec3.directionFromRotation(0, phathom.yBodyRot);
    }

    /** On a wall it hangs head down and turned towards what it watches. On a ceiling it simply faces it. */
    private static Vec3 hangingForward(Phathom phathom, Vec3 up, Vec3 facing) {
        if (up.y < -0.5) return facing;
        Vec3 sideways = Vectors.reject(bodyFacing(phathom), up);
        return sideways.scale(0.9).add(0, -0.8, 0);
    }

    private static Vec3 mix(Vec3 a, Vec3 b, float amount, Vec3 fallback) {
        return Vectors.normalizeOr(a.scale(1 - amount).add(b.scale(amount)), Vectors.perpendicular(fallback, b));
    }

    private Vec3 nose() {
        return new Vec3(this.body.transform(new Vector3f(0, 0, -1)));
    }

    private void settle(Action action, float progress, boolean air) {
        float wanted = action == Action.CROUCH ? 4.5F * Math.min(1, progress + 0.3F) : action == Action.SHRIEK ? progress < 0.5F ? 2 : -1.5F : 0;
        if (!air && this.lastAction.flying()) this.sinkSpeed = 2.4F;
        this.sinkSpeed = (this.sinkSpeed + (wanted - this.sink) * 0.35F) * 0.6F;
        this.sink = air ? this.sink * 0.5F : Mth.clamp(this.sink + this.sinkSpeed, -3, 6);
        float reach = action == Action.SHRIEK ? progress < 0.5F ? -1 : 2 : action == Action.SWIPE && progress > 0.3F && progress < 0.6F ? 1 : 0;
        this.stretch += (reach - this.stretch) * 0.5F;
    }

    // ---- The feet

    private void step(Phathom phathom, Vec3 center, Vec3 velocity, Action action, boolean air, float progress) {
        if (!phathom.isAlive()) air = true;
        this.ground = away(phathom.surface());
        boolean landed = this.started && this.flying && !air;
        if (!this.started) {
            this.flying = air;
            for (int i = 0; i < FEET; i++) this.feet[i].put(air ? new Vec3(REST[i]) : this.toWorld(REST[i], center));
        }
        if (air != this.flying) {
            this.flying = air;
            for (Foot foot : this.feet) foot.put(air ? this.toBody(foot.at, center.subtract(velocity)) : this.toWorld(foot.at.toVector3f(), center));
        }
        for (int i = 0; i < FEET; i++) {
            Foot foot = this.feet[i];
            foot.last = foot.at;
            if (air) {
                foot.at = foot.at.lerp(new Vec3(phathom.isAlive() ? airborne(i, progress) : curled(i)), 0.4);
            } else if (landed) {
                foot.at = foothold(phathom, foot.at, this.ground);
            } else if (action == Action.SWIPE && i == this.side) {
                foot.length = 0;
                foot.at = foot.at.lerp(this.toWorld(swiping(i, phathom.actionTicks()), center), 0.65);
            } else {
                this.walk(phathom, foot, i, center, velocity);
            }
        }
    }

    private void walk(Phathom phathom, Foot foot, int index, Vec3 center, Vec3 velocity) {
        double speed = velocity.length();
        int length = speed > 0.2 ? 3 : 5;
        Vec3 rest = this.toWorld(REST[index], center).add(velocity.scale(length * 0.5 + 1.5));
        Vec3 up = away(phathom.surface());
        if (!foot.stepping()) {
            double off = Vectors.reject(rest.subtract(foot.at), up).length();
            boolean lost = foot.at.distanceTo(rest) > 1.1;
            // Diagonal pairs take turns, unless a foot is far behind.
            Foot across = this.feet[index ^ 1], behind = this.feet[index ^ 2];
            if (off < STRIDE && !lost || !lost && (across.stepping() || behind.stepping())) return;
            foot.from = foot.at;
            foot.to = foothold(phathom, rest, up);
            foot.step = 0;
            foot.length = length;
        }
        foot.step++;
        float progress = (float) foot.step / foot.length;
        // The body has moved on since the step began.
        foot.to = foot.to.add(velocity.scale(0.5));
        foot.at = foot.from.lerp(foot.to, ease(progress)).add(up.scale(Mth.sin(progress * Mth.PI) * LIFT));
        if (foot.step >= foot.length) {
            foot.length = 0;
            foot.at = foothold(phathom, foot.to, up);
        }
    }

    /** The real surface near a point, so claws rest on slabs and steps instead of hovering beside them. */
    private static Vec3 foothold(Phathom phathom, Vec3 point, Vec3 up) {
        BlockHitResult hit = phathom.level().clip(new ClipContext(point.add(up.scale(0.65)), point.subtract(up.scale(0.65)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, phathom));
        return hit.getType() == HitResult.Type.MISS || hit.isInside() ? point : hit.getLocation();
    }

    /** Pushed out behind at first, spread wide like the wings they are, then reaching for the landing. */
    private static Vector3f airborne(int index, float progress) {
        float side = Math.signum(REST[index].x), end = Math.signum(REST[index].z);
        if (progress < 0.25F) return new Vector3f(side * 0.6F, -0.5F, end < 0 ? 0.05F : 1.15F);
        if (progress < 0.7F) return new Vector3f(side * 1.1F, -0.12F, end < 0 ? -0.35F : 0.75F);
        return new Vector3f(side * 0.7F, -0.58F, end < 0 ? -0.8F : 0.5F);
    }

    private static Vector3f curled(int index) {
        return new Vector3f(REST[index].x * 0.45F, -0.3F, REST[index].z * 0.5F);
    }

    /** Raised beside the head, then raked down across the front. */
    private static Vector3f swiping(int index, int tick) {
        float side = Math.signum(REST[index].x);
        if (tick < 5) return new Vector3f(side * 0.95F, 0.55F, -0.7F);
        if (tick < 8) return new Vector3f(side * 0.35F, 0.2F, -1.3F);
        if (tick < 11) return new Vector3f(side * -0.25F, -0.3F, -1.15F);
        return REST[index];
    }

    private Vec3 toWorld(Vector3f place, Vec3 center) {
        return center.add(new Vec3(this.body.transform(new Vector3f(place))));
    }

    private Vec3 toBody(Vec3 place, Vec3 center) {
        return new Vec3(new Quaternionf(this.body).conjugate().transform(place.subtract(center).toVector3f()));
    }

    // ---- The neck and the tail

    private void neck(Phathom phathom) {
        Quaternionf third = new Quaternionf().slerp(this.level(phathom, 1), 1 / 3F);
        this.bend.slerp(third, this.started ? 0.45F : 1).normalize();
        if (!this.started) this.lastBend = new Quaternionf(this.bend);
    }

    /** The head's attitude in body space. Its own is always level with the world, whatever the body does. */
    private Quaternionf level(Phathom phathom, float partialTick) {
        Vec3 look = Vec3.directionFromRotation(0, Mth.rotLerp(partialTick, phathom.yHeadRotO, phathom.yHeadRot));
        return this.orientation(partialTick).conjugate().mul(FlightModel.orientation(look, Vectors.UP));
    }

    private void tail(Quaternionf before, boolean air) {
        Quaternionf change = before.conjugate().mul(this.body);
        float sign = change.w < 0 ? -2 : 2;
        this.tailYaw += (Mth.clamp(change.y * sign * 2.5F, -0.8F, 0.8F) - this.tailYaw) * 0.3F;
        this.tailPitch += ((air ? -0.45F : 0) + Mth.clamp(change.x * sign * 2, -0.6F, 0.6F) - this.tailPitch) * 0.3F;
    }

    // ---- For the renderer

    public Quaternionf orientation(float partialTick) {
        return new Quaternionf(this.lastBody).slerp(this.body, partialTick).rotateX(Mth.lerp(partialTick, this.lastFlip, this.flip));
    }

    /** Where a claw is, in body space. */
    public Vector3f foot(int index, float partialTick, Vec3 center) {
        Foot foot = this.feet[index];
        Vec3 at = foot.last.lerp(foot.at, partialTick);
        return this.flying ? at.toVector3f() : this.orientation(partialTick).conjugate().transform(at.add(this.ground.scale(SOLE)).subtract(center).toVector3f());
    }

    /** Which way is away from the ground, in body space. */
    public Vector3f up(float partialTick) {
        return this.flying ? new Vector3f(0, 1, 0) : this.orientation(partialTick).conjugate().transform(this.ground.toVector3f());
    }

    /** The attitude of the head in body space. */
    public Quaternionf head(Phathom phathom, float partialTick) {
        return this.level(phathom, partialTick);
    }

    public Quaternionf bend(float partialTick) {
        return new Quaternionf(this.lastBend).slerp(this.bend, partialTick);
    }

    public float sink(float partialTick) {
        return Mth.lerp(partialTick, this.lastSink, this.sink);
    }

    /** How far the neck reaches out, in pixels. */
    public float stretch(float partialTick) {
        return Mth.lerp(partialTick, this.lastStretch, this.stretch);
    }

    public float tailYaw(float partialTick) {
        return Mth.lerp(partialTick, this.lastTailYaw, this.tailYaw);
    }

    public float tailPitch(float partialTick) {
        return Mth.lerp(partialTick, this.lastTailPitch, this.tailPitch);
    }
}
