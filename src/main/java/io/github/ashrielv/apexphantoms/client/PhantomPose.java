package io.github.ashrielv.apexphantoms.client;

import io.github.ashrielv.apexphantoms.ApexPhantoms;
import io.github.ashrielv.apexphantoms.flight.FlightModel;
import io.github.ashrielv.apexphantoms.flight.Vectors;
import io.github.ashrielv.apexphantoms.flight.Wings;
import io.github.ashrielv.apexphantoms.network.PhantomFlightPayload;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Smooths what the server sends into the position, orientation, wing beat, rings and sounds of one phantom. */
public final class PhantomPose {
    private static final int SILENCE = 10;
    private static final double SNAP_DISTANCE = 16;
    private static final double RING_SPACING = 1.1;

    private Quaternionf orientation;
    private Quaternionf lastOrientation;
    private Quaternionf wantedOrientation = new Quaternionf();
    private Vec3 position = Vec3.ZERO;
    private Vec3 velocity = Vec3.ZERO;
    private Wings wings = Wings.FLAP;
    private boolean fresh;
    private int age = SILENCE;

    private int rings;
    private double ringGap;

    private float phase, lastPhase;
    private float flap = 1, lastFlap = 1;
    private float sweep, lastSweep;
    private float kick, lastKick;
    /** How fast the body turns around its own axes, in radians per tick: pitch, yaw, roll. */
    private final Vector3f turn = new Vector3f(), lastTurn = new Vector3f();

    public void receive(PhantomFlightPayload payload) {
        this.wantedOrientation = payload.orientation();
        this.position = payload.position();
        this.velocity = payload.velocity();
        this.wings = payload.wings();
        if (payload.rings() > 0) {
            this.rings += payload.rings();
            this.ringGap = 0;
            this.kick = 1;
        }
        this.fresh = true;
        this.age = 0;
    }

    /** False while the server is not flying this phantom, for instance because it has no AI. */
    public boolean live() {
        return this.age < SILENCE;
    }

    public void tick(Phantom phantom) {
        if (this.age < SILENCE) this.age++;
        if (this.live()) this.move(phantom);
        else this.wantedOrientation = FlightModel.orientation(phantom.getLookAngle(), Vectors.perpendicular(phantom.getLookAngle(), Vectors.UP));
        this.turn(phantom);
        this.beat(phantom);
        if (!phantom.isInvisible()) this.trail(phantom);
        this.fresh = false;
    }

    private void move(Phantom phantom) {
        // Between packets the phantom keeps flying, so it is drawn where it is and not where it was.
        if (!this.fresh) this.position = this.position.add(this.velocity);
        Vec3 next = phantom.position().add(this.velocity);
        next = next.distanceToSqr(this.position) > SNAP_DISTANCE * SNAP_DISTANCE ? this.position : next.lerp(this.position, 0.4);
        Vec3 from = phantom.position();
        phantom.setPos(next);
        phantom.setDeltaMovement(this.velocity);
        Vector3f nose = this.wantedOrientation.transform(new Vector3f(0, 0, -1));
        Vec3 forward = new Vec3(nose);
        phantom.setYRot(Vectors.yRot(forward));
        phantom.setXRot(Vectors.xRot(forward));
        this.leaveRings(phantom, from, next);
    }

    private void leaveRings(Phantom phantom, Vec3 from, Vec3 to) {
        Vec3 step = to.subtract(from);
        double length = step.length();
        if (this.rings <= 0 || length < 0.05) return;
        Vec3 direction = step.scale(1 / length);
        Vec3 middle = new Vec3(0, phantom.getBbHeight() * 0.5, 0);
        double scale = phantom.getScale() * (1 + 0.15 * phantom.getPhantomSize());
        double at = this.ringGap;
        for (; at < length && this.rings > 0; at += RING_SPACING, this.rings--) {
            Vec3 ring = from.add(direction.scale(at)).add(middle);
            Vec3 facing = direction.scale(scale);
            phantom.level().addParticle(ApexPhantoms.SONIC_RING.get(), ring.x, ring.y, ring.z, facing.x, facing.y, facing.z);
        }
        this.ringGap = Math.max(0, at - length);
    }

    private void turn(Phantom phantom) {
        if (this.orientation == null) this.orientation = new Quaternionf(this.wantedOrientation);
        this.lastOrientation = new Quaternionf(this.orientation);
        this.orientation.slerp(this.wantedOrientation, 0.6F).normalize();
        this.lastTurn.set(this.turn);
        Quaternionf change = new Quaternionf(this.lastOrientation).conjugate().mul(this.orientation);
        float sign = change.w < 0 ? -2 : 2;
        this.turn.lerp(new Vector3f(change.x, change.y, change.z).mul(sign), 0.4F);
    }

    private void beat(Phantom phantom) {
        this.lastFlap = this.flap;
        this.lastSweep = this.sweep;
        this.lastPhase = this.phase;
        this.lastKick = this.kick;
        this.flap += (this.wings.flapSize - this.flap) * 0.2F;
        this.sweep += (this.wings.sweep - this.sweep) * 0.3F;
        this.kick *= 0.8F;
        this.phase += Phantom.FLAP_DEGREES_PER_TICK * Mth.DEG_TO_RAD * this.wings.flapSpeed;
        boolean downstroke = Mth.cos(this.lastPhase) > 0 && Mth.cos(this.phase) <= 0;
        if (downstroke && this.flap > 0.5F && !phantom.isSilent()) {
            phantom.level().playLocalSound(phantom.getX(), phantom.getY(), phantom.getZ(), SoundEvents.PHANTOM_FLAP, phantom.getSoundSource(),
                    0.95F + phantom.getRandom().nextFloat() * 0.05F, 0.95F + phantom.getRandom().nextFloat() * 0.05F, false);
        }
    }

    /** Vanilla's wingtip dust, following the wingtips through any roll. */
    private void trail(Phantom phantom) {
        float size = phantom.getScale() * (1 + 0.15F * phantom.getPhantomSize());
        float reach = Mth.lerp(this.sweep, 1.33F, 0.8F) * size, back = this.sweep * 0.9F * size;
        for (int side = -1; side <= 1; side += 2) {
            Vector3f tip = this.orientation.transform(new Vector3f(side * reach, 0, back));
            phantom.level().addParticle(ParticleTypes.MYCELIUM, phantom.getX() + tip.x, phantom.getY(0.5) + tip.y, phantom.getZ() + tip.z, 0, 0, 0);
        }
    }

    // ---- For the renderer

    public Quaternionf orientation(float partialTick) {
        if (this.orientation == null) return new Quaternionf(this.wantedOrientation);
        return new Quaternionf(this.lastOrientation).slerp(this.orientation, partialTick);
    }

    public float phase(float partialTick) {
        return Mth.lerp(partialTick, this.lastPhase, this.phase);
    }

    public float flap(float partialTick) {
        return Mth.lerp(partialTick, this.lastFlap, this.flap);
    }

    public float sweep(float partialTick) {
        return Mth.lerp(partialTick, this.lastSweep, this.sweep);
    }

    /** Jumps to one with every shriek and fades. */
    public float kick(float partialTick) {
        return Mth.lerp(partialTick, this.lastKick, this.kick);
    }

    public Vector3f turn(float partialTick) {
        return new Vector3f(this.lastTurn).lerp(this.turn, partialTick);
    }
}
