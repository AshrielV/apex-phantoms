package io.github.ashrielv.apexphantoms.ai;

import io.github.ashrielv.apexphantoms.ApexPhantoms;
import io.github.ashrielv.apexphantoms.Config;
import io.github.ashrielv.apexphantoms.flight.Airspace;
import io.github.ashrielv.apexphantoms.flight.DiveCurve;
import io.github.ashrielv.apexphantoms.flight.ElytraPhysics;
import io.github.ashrielv.apexphantoms.flight.FlightModel;
import io.github.ashrielv.apexphantoms.flight.PlayerFlight;
import io.github.ashrielv.apexphantoms.flight.Vectors;
import io.github.ashrielv.apexphantoms.flight.Wings;
import io.github.ashrielv.apexphantoms.network.PhantomFlightPayload;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Hunts players. Each tick {@link #think} picks a heading and {@link #fly} lets the flight model carry it out.
 *
 * <pre>
 * On the ground:  SCAN -> CIRCLE -> DIVE_BOMB (once, boosted) or DIVE -> BREAK_AWAY -> CIRCLE ...
 * In the air:     any of these -> ALIGN -> PURSUE -> STRIKE -> BREAK_AWAY -> PURSUE ...
 * </pre>
 */
public final class PhantomBrain {
    public enum State {
        /** No sight of anyone. Circles where the nearest player should be. */
        SCAN,
        /** Locked on to a player on the ground, looking for a clear way in. */
        CIRCLE,
        /** The surprise attack: straight at the player, shrieking. */
        DIVE_BOMB,
        /** Every later attack: a low pass or a plunge, on gravity alone. */
        DIVE,
        /** Snaps out of an attack and climbs away. */
        BREAK_AWAY,
        /** Someone took off: turns to match their course. */
        ALIGN,
        /** Keeps pace with a flying player and slowly gains. */
        PURSUE,
        /** Boosts into a flying player. */
        STRIKE
    }

    private static final TargetingConditions PREY = TargetingConditions.forCombat().ignoreLineOfSight().ignoreInvisibilityTesting();
    /** Once locked on, a phantom follows a player on the ground this many times further than it could have spotted them. */
    private static final double LOCKED_SIGHT = 2.5;
    private static final int FORGET_TICKS = 100;
    private static final double COMMIT_DISTANCE = 7;
    private static final double COMMITTED_TURN = 6;
    private static final double CAT_RANGE = 16;
    private static final int STRIKE_COOLDOWN = 80;
    /** How much faster than its prey it flies during a strike, in blocks per tick. */
    private static final double STRIKE_CLOSING = 0.9;
    private static final double RINGS_PER_SPEED = 9;
    private static final int MAX_RINGS = 60;

    private final Phantom phantom;
    private final Airspace airspace;
    private final RandomSource random;
    @Nullable
    private FlightModel flight;
    private FlightModel.Controls controls;
    private Wings wings = Wings.FLAP;

    private State state = State.SCAN;
    private int stateTicks;
    @Nullable
    private Player prey;
    private int unseenTicks;
    /** Set after the first attack or chase. There is only one surprise. */
    private boolean revealed;

    // Circling
    private Vec3 anchor;
    private double orbitRadius;
    private double orbitHeight;
    private int orbitDirection;
    private int attackDelay;
    /** Time spent ready to attack without a way in. */
    private int waitingTicks;
    private DiveCurve.Shape nextDive;
    @Nullable
    private Vec3 launchPoint;

    // Attacking
    @Nullable
    private DiveCurve curve;
    private boolean closing;
    private double closest;
    private boolean contact;
    private Vec3 lastPreyPosition = Vec3.ZERO;
    private Vec3 exit = Vectors.UP;
    private boolean boostOut;
    /** Whether it is breaking away from a flying player. */
    private boolean peelingOff;

    // Chasing
    private int impulsesSeen;
    private int strikeCooldown;
    private int shriekCooldown;

    // Avoiding terrain
    private Vec3 detour;
    private int detourTicks;

    private int ringsToSend;

    public PhantomBrain(Phantom phantom) {
        this.phantom = phantom;
        this.airspace = new Airspace(phantom);
        this.random = phantom.getRandom();
        this.nextDive = this.random.nextBoolean() ? DiveCurve.Shape.LOW_PASS : DiveCurve.Shape.PLUNGE;
        this.pickOrbit();
    }

    // ---- Thinking

    /** Picks a heading for this tick. */
    public void think() {
        FlightModel flight = this.flight();
        this.stateTicks++;
        if (this.strikeCooldown > 0) this.strikeCooldown--;
        if (this.shriekCooldown > 0) this.shriekCooldown--;
        this.look();

        this.wings = Wings.GLIDE;
        this.controls = null;
        switch (this.state) {
            case SCAN -> this.scan();
            case CIRCLE -> this.circle();
            case DIVE_BOMB -> this.diveBomb();
            case DIVE -> this.dive();
            case BREAK_AWAY -> this.breakAway();
            case ALIGN -> this.align();
            case PURSUE -> this.pursue();
            case STRIKE -> this.strike();
        }
        if (this.controls == null) this.steer(flight.forward(), 4, false);
        if (this.phantom.isInWater() || this.phantom.isInLava()) {
            this.controls = new FlightModel.Controls(Vectors.UP, Math.toRadians(20), true, 0, 0, false);
            this.wings = Wings.CLIMB;
        }
        if (this.prey != null) this.lastPreyPosition = this.prey.position();
    }

    private void enter(State state) {
        this.state = state;
        this.stateTicks = 0;
        this.contact = false;
        this.closest = Double.MAX_VALUE;
        this.closing = false;
        this.detourTicks = 0;
        if (state == State.CIRCLE || state == State.SCAN) {
            this.launchPoint = null;
            this.pickOrbit();
        }
    }

    /** Keeps track of the current prey and looks for a new one while there is none. */
    private void look() {
        if (this.prey != null && !this.canHunt(this.prey)) this.lose();
        if (this.prey != null) {
            this.phantom.setNoActionTime(0); // no random despawning in the middle of a hunt
            boolean flying = PlayerFlight.of(this.prey).airborne();
            double range = flying ? Config.airSight() : Config.groundSight() * LOCKED_SIGHT;
            boolean seen = this.phantom.distanceToSqr(this.prey) < range * range && this.canSee(this.prey);
            this.unseenTicks = seen ? 0 : this.unseenTicks + 1;
            if (this.unseenTicks > FORGET_TICKS) this.lose();
            else if (flying && (this.state == State.SCAN || this.state == State.CIRCLE || this.state == State.BREAK_AWAY && !this.peelingOff)) this.chase();
            return;
        }

        // A phantom without prey notices a take-off anywhere in its wide air sight, and people on the ground only when close.
        boolean lookDown = (this.phantom.tickCount + this.phantom.getId()) % 4 == 0;
        Player best = null;
        double bestDistance = Double.MAX_VALUE;
        boolean bestFlying = false;
        for (Player player : this.phantom.level().players()) {
            boolean flying = PlayerFlight.of(player).airborne();
            if (!flying && !lookDown || bestFlying && !flying) continue;
            double range = (flying ? Config.airSight() : Config.groundSight()) * (player.isInvisible() ? player.getVisibilityPercent(this.phantom) : 1);
            double distance = this.phantom.distanceToSqr(player);
            if (distance > range * range || distance >= bestDistance && flying == bestFlying) continue;
            if (!this.canHunt(player) || !this.canSee(player)) continue;
            best = player;
            bestDistance = distance;
            bestFlying = flying;
        }
        if (best == null) return;
        this.prey = best;
        this.lastPreyPosition = best.position();
        this.unseenTicks = 0;
        this.phantom.setTarget(best);
        if (bestFlying) this.chase();
        else {
            this.enter(State.CIRCLE);
            this.attackDelay = this.revealed ? this.pause() : 10 + this.random.nextInt(40);
        }
    }

    private boolean canHunt(Player player) {
        return player.level() == this.phantom.level() && !player.isCreative() && !player.isSpectator() && this.phantom.canAttack(player, PREY);
    }

    private boolean canSee(Player player) {
        return this.airspace.loaded(this.phantom.position(), player.position()) && this.phantom.getSensing().hasLineOfSight(player);
    }

    private void lose() {
        this.prey = null;
        this.unseenTicks = 0;
        this.phantom.setTarget(null);
        if (this.state != State.BREAK_AWAY) this.enter(State.SCAN);
    }

    // ---- On the ground

    private void scan() {
        Player nearest = null;
        double best = 96 * 96;
        for (Player player : this.phantom.level().players()) {
            double x = player.getX() - this.phantom.getX(), z = player.getZ() - this.phantom.getZ();
            if (x * x + z * z < best && this.canHunt(player)) {
                best = x * x + z * z;
                nearest = player;
            }
        }
        if (nearest != null) this.anchor = nearest.position();
        if (this.stateTicks % 160 == 0) this.pickOrbit(); // another angle might see more
        this.orbit(this.anchor);
    }

    private void circle() {
        Player prey = this.prey;
        if (prey == null) {
            this.enter(State.SCAN);
            this.scan();
            return;
        }
        this.anchor = prey.position();
        if (this.attackDelay > 0) this.attackDelay--;
        if (this.attackDelay == 0) {
            this.waitingTicks++;
            if (this.stateTicks % 3 == 0) {
                if (this.unseenTicks == 0 && this.findAttack(prey)) return;
                if (this.launchPoint == null && this.stateTicks % 6 == 0) this.launchPoint = this.findLaunchPoint(prey);
            }
        }

        if (this.launchPoint != null) {
            Vec3 way = this.launchPoint.subtract(this.phantom.position());
            if (way.lengthSqr() < 4 || this.stateTicks % 100 == 0) this.launchPoint = null;
            else {
                this.steer(way.normalize(), 7, false);
                this.wings = Wings.FLAP;
                return;
            }
        }
        this.orbit(this.anchor);
    }

    /** Attacks if there is a clear way in from right here. */
    private boolean findAttack(Player prey) {
        Vec3 from = this.phantom.position(), to = middle(prey);
        if (!this.revealed) {
            if (from.distanceTo(to) > Config.groundSight() * 1.3 || !this.airspace.clear(from, to)) return false;
            this.curve = null;
            this.waitingTicks = 0;
            this.enter(State.DIVE_BOMB);
            return true;
        }
        double run = to.subtract(from).horizontalDistance();
        // Both curves need a run-up. If none has worked for a while, any way in will do.
        DiveCurve.Shape shape = this.nextDive;
        if (this.waitingTicks > 300) shape = DiveCurve.Shape.STRAIGHT;
        else if (this.waitingTicks > 150) shape = shape == DiveCurve.Shape.PLUNGE ? DiveCurve.Shape.LOW_PASS : DiveCurve.Shape.PLUNGE;
        if (shape != DiveCurve.Shape.STRAIGHT && run < this.runUp() - 5) return false;
        // Starting a dive while flying away from the player would only waste the run-up.
        boolean ready = this.launchPoint != null && this.launchPoint.distanceTo(from) < 5;
        if (!ready && this.flight().forward().dot(to.subtract(from).normalize()) < -0.1) return false;
        DiveCurve candidate = new DiveCurve(shape, from);
        if (!this.airspace.clear(candidate, to)) return false;
        this.curve = candidate;
        this.waitingTicks = 0;
        this.nextDive = this.random.nextInt(4) == 0 ? this.nextDive : this.nextDive == DiveCurve.Shape.PLUNGE ? DiveCurve.Shape.LOW_PASS : DiveCurve.Shape.PLUNGE;
        this.enter(State.DIVE);
        return true;
    }

    private double runUp() {
        return Config.circleHeight() * 0.9;
    }

    /** Tries a few random places around the player for one with a clear way both there and in. */
    @Nullable
    private Vec3 findLaunchPoint(Player prey) {
        Vec3 to = middle(prey);
        double height = Config.circleHeight();
        boolean straight = !this.revealed || this.waitingTicks > 300;
        for (int i = 0; i < 5; i++) {
            double angle = this.random.nextDouble() * Math.PI * 2;
            double run = straight ? height * this.random.nextDouble() : Mth.lerp(this.random.nextDouble(), this.runUp(), height * 1.4);
            double rise = Mth.lerp(this.random.nextDouble(), height * 0.3, height);
            Vec3 point = to.add(Math.cos(angle) * run, rise, Math.sin(angle) * run);
            boolean way = straight ? this.airspace.clear(point, to) : this.airspace.clear(new DiveCurve(this.nextDive, point), to);
            if (way && this.airspace.clear(this.phantom.position(), point)) return point;
        }
        return null;
    }

    private void pickOrbit() {
        double height = Config.circleHeight();
        this.orbitDirection = this.random.nextBoolean() ? 1 : -1;
        this.orbitHeight = height * Mth.lerp(this.random.nextDouble(), 0.9, 1.0);
        if (this.state != State.SCAN && this.revealed) this.orbitRadius = height * Mth.lerp(this.random.nextDouble(), 0.95, 1.2); // room for a run-up
        else { // close enough to spot someone on the ground
            double sight = Config.groundSight();
            this.orbitRadius = Math.max(6, Math.sqrt(Math.max(0, sight * sight - this.orbitHeight * this.orbitHeight)) * Mth.lerp(this.random.nextDouble(), 0.4, 0.85));
        }
    }

    private int pause() {
        int average = Config.ticksBetweenAttacks();
        return average / 2 + this.random.nextInt(average + 1);
    }

    private void orbit(Vec3 center) {
        Vec3 position = this.phantom.position();
        double x = position.x - center.x, z = position.z - center.z;
        double distance = Math.max(0.01, Math.sqrt(x * x + z * z));
        x /= distance;
        z /= distance;
        double outward = Mth.clamp((this.orbitRadius - distance) / this.orbitRadius * 2, -2.5, 1);
        double height = center.y + this.orbitHeight;
        if (this.state == State.SCAN && !this.phantom.level().dimensionType().hasCeiling()) {
            // The player may be deep below. Stay over the surface and wait for them there.
            height = Math.max(height, this.phantom.level().getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(position.x), Mth.floor(position.z)) + 8);
        }
        double climb = Mth.clamp((height - position.y) * 0.07, -0.8, 0.8);
        Vec3 heading = new Vec3(-z * this.orbitDirection + x * outward, 0, x * this.orbitDirection + z * outward).normalize().add(0, climb, 0).normalize();
        double off = Math.toDegrees(Vectors.angle(this.flight().forward(), heading));
        double speed = this.phantom.getDeltaMovement().length();
        this.steer(heading, Mth.clamp(off * 0.2, 2.5, 9), true, speed > FlightModel.CRUISE_SPEED * 1.4 ? 0.02 : 0, 0, false);
        this.wings = speed > FlightModel.CRUISE_SPEED * 1.05 && climb < 0.3 ? Wings.GLIDE : Wings.FLAP;
    }

    private void diveBomb() {
        Player prey = this.prey;
        if (prey == null || this.attackIsOver(prey)) {
            this.pullOut(false);
            return;
        }
        Vec3 way = this.lead(prey).subtract(this.phantom.position());
        Vec3 heading = way.normalize();
        // Point first, then shriek.
        if (!this.revealed && (Vectors.angle(this.flight().forward(), heading) < Math.toRadians(15) || this.stateTicks > 12)) {
            this.revealed = true;
            this.shriek(Config.groundBoostSpeed(), 8, 3);
        }
        this.aim(heading, this.committed(prey) ? COMMITTED_TURN : 18);
        this.wings = Wings.TUCK;
    }

    /** In the last moments of a dive it is going too fast to follow someone who jumps aside. */
    private boolean committed(Player prey) {
        return this.revealed && this.phantom.distanceTo(prey) < COMMIT_DISTANCE;
    }

    private void dive() {
        Player prey = this.prey;
        if (prey == null || this.curve == null || this.attackIsOver(prey)) {
            this.pullOut(true);
            return;
        }
        double speed = this.phantom.getDeltaMovement().length();
        Vec3 aim = this.curve.aim(this.phantom.position(), this.lead(prey), Math.max(4, speed * 4.5));
        if (this.curve.shape() == DiveCurve.Shape.LOW_PASS && this.curve.progress() < 0.95) {
            Vec3 raised = this.airspace.aboveGround(aim, 0.8);
            if (raised != null) aim = raised;
        }
        this.aim(Vectors.normalizeOr(aim.subtract(this.phantom.position()), this.flight().forward()), this.committed(prey) ? COMMITTED_TURN : 22);
        this.wings = this.flight().forward().y > -0.25 ? Wings.GLIDE : Wings.TUCK;
    }

    /** Where the player will be when the phantom gets there. */
    private Vec3 lead(Player prey) {
        double speed = Math.max(0.8, this.phantom.getDeltaMovement().length());
        double time = Math.min(12, this.phantom.distanceTo(prey) / speed);
        Vec3 drift = PlayerFlight.of(prey).velocity().multiply(1, 0, 1).scale(time);
        double length = drift.length();
        if (length > 5) drift = drift.scale(5 / length);
        // Steep dives go for the head, so that there is room left to pull out.
        boolean steep = this.curve == null || this.curve.shape() != DiveCurve.Shape.LOW_PASS;
        return new Vec3(prey.getX(), prey.getY(steep ? 0.85 : 0.55), prey.getZ()).add(drift);
    }

    private static Vec3 middle(LivingEntity entity) {
        return new Vec3(entity.getX(), entity.getY(0.55), entity.getZ());
    }

    /** Whether a dive has hit, missed, crashed or been driven off. */
    private boolean attackIsOver(Player prey) {
        if (this.contact || this.stateTicks > 120) return true;
        if (this.stateTicks > 3 && (this.phantom.horizontalCollision || this.phantom.verticalCollision)) return true;
        if (this.drivenOff()) return true;
        double distance = this.phantom.position().distanceTo(middle(prey));
        this.closest = Math.min(this.closest, distance);
        if (distance < 8) this.closing = true;
        return this.closing && distance > this.closest + 0.5;
    }

    /** Taking damage or meeting a cat ends an attack, as in vanilla. */
    private boolean drivenOff() {
        if (this.phantom.hurtTime > 0 && this.phantom.hurtTime == this.phantom.hurtDuration - 1) return true;
        if (this.stateTicks % 10 != 0) return false;
        List<Cat> cats = this.phantom.level().getEntitiesOfClass(Cat.class, this.phantom.getBoundingBox().inflate(CAT_RANGE), EntitySelector.ENTITY_STILL_ALIVE);
        cats.forEach(Cat::hiss);
        return !cats.isEmpty();
    }

    /** Snaps out of an attack on someone on the ground, into a steep banking climb. */
    private void pullOut(boolean boost) {
        Vec3 forward = this.flight().forward();
        Vec3 level = Vectors.normalizeOr(forward.multiply(1, 0, 1), Vec3.directionFromRotation(0, this.phantom.getYRot()));
        this.exit = this.exitDirection(level, 1.7);
        this.boostOut = boost;
        this.peelingOff = false;
        this.enter(State.BREAK_AWAY);
        this.breakAway();
    }

    /** A direction up and to one side of the current course, wherever there is more room. */
    private Vec3 exitDirection(Vec3 level, double steepness) {
        double side = this.random.nextBoolean() ? 1 : -1;
        Vec3 from = this.phantom.position().add(0, 0.8, 0);
        for (int i = 0; i < 6; i++) {
            double turn = Math.toRadians(30 + 30 * (i / 2)) * (i % 2 == 0 ? side : -side);
            Vec3 candidate = Vectors.rotate(level, Vectors.UP, turn).add(0, steepness, 0).normalize();
            if (this.airspace.clear(from, candidate, 14)) return candidate;
        }
        return this.airspace.openDirection(from, level.add(0, steepness, 0).normalize(), 8);
    }

    private void breakAway() {
        boolean airborne = this.prey != null && PlayerFlight.of(this.prey).airborne();
        Vec3 velocity = this.phantom.getDeltaMovement();
        boolean turned = Vectors.angle(this.flight().forward(), this.exit) < Math.toRadians(35);
        if ((turned || this.stateTicks > 8) && (this.boostOut || !this.peelingOff && velocity.length() < 0.8) && this.shriekCooldown == 0) {
            this.boostOut = false;
            this.shriek(Config.groundBoostSpeed(), 7, 3);
            this.shriekCooldown = 40;
        }
        // The first moments snap the nose up. After that it banks around.
        double brake = airborne && this.peelingOff ? this.airbrake(velocity.length(), Math.max(0.9, PlayerFlight.of(this.prey).velocity().length()), 0.07) : 0;
        this.steer(this.exit, !this.peelingOff && this.stateTicks < 2 ? 60 : 27, true, brake, 0, true);
        this.wings = Wings.CLIMB;

        if (this.peelingOff) {
            if (this.stateTicks > 18) {
                if (airborne) this.enter(State.PURSUE);
                else this.landed();
            }
            return;
        }
        double floor = this.prey == null ? this.anchor.y : this.prey.getY();
        if (this.stateTicks > 70 || this.stateTicks > 8 && this.phantom.getY() > floor + Config.circleHeight() * 0.85) {
            if (this.prey == null) this.enter(State.SCAN);
            else {
                this.enter(State.CIRCLE);
                this.attackDelay = this.pause();
            }
        }
    }

    // ---- In the air

    private void chase() {
        this.revealed = true;
        this.impulsesSeen = PlayerFlight.of(this.prey).impulses();
        this.enter(State.ALIGN);
    }

    private void align() {
        Player prey = this.prey;
        PlayerFlight target = PlayerFlight.of(prey);
        if (!target.airborne()) {
            this.landed();
            return;
        }
        Vec3 course = target.velocity().length() > 0.15 ? target.velocity().normalize() : prey.getLookAngle();
        // Someone who has only just left the ground may still be dropping. Match their heading, not their fall.
        if (course.y < -0.5) course = new Vec3(course.x, -0.5, course.z).normalize();
        course = this.airspace.openDirection(this.phantom.position(), course, 8);
        this.aim(course, 28);
        if (Vectors.angle(this.flight().forward(), course) < Math.toRadians(12) || this.stateTicks > 10) {
            this.shriek(this.chaseVelocity(target, Config.closingSpeed()).length() + 0.3, 8, 8);
            this.enter(State.PURSUE);
        }
        this.wings = Wings.CHASE;
    }

    private void pursue() {
        Player prey = this.prey;
        PlayerFlight target = PlayerFlight.of(prey);
        if (!target.airborne()) {
            this.landed();
            return;
        }
        double distance = this.phantom.distanceTo(prey);
        if (distance < Config.strikeDistance() && this.strikeCooldown == 0 && this.unseenTicks == 0) {
            this.enter(State.STRIKE);
            this.shriek(Math.max(this.phantom.getDeltaMovement().length() + 0.3, this.chaseVelocity(target, STRIKE_CLOSING).length()), 6, 8);
            this.strike();
            return;
        }

        // Between strikes it hangs back just out of reach.
        double closing = Config.closingSpeed() + Math.min(0.2, distance * 0.002);
        double ahead = -middle(prey).subtract(this.phantom.position()).dot(Vectors.normalizeOr(target.velocity(), Vec3.ZERO));
        if (this.strikeCooldown > 0 && distance < Config.strikeDistance() * 1.6) closing = -0.05;
        else if (ahead > 4) closing += Math.min(0.6, ahead * 0.03); // overshot: drop back in instead of drifting along in front
        Vec3 wanted = this.chaseVelocity(target, closing);
        double wantedSpeed = Math.max(FlightModel.CRUISE_SPEED, wanted.length());
        double speed = this.phantom.getDeltaMovement().length();

        boolean preyBoosted = target.impulses() != this.impulsesSeen;
        this.impulsesSeen = target.impulses();
        boolean aligned = Vectors.angle(this.flight().forward(), wanted) < Math.toRadians(40);
        // Their boost has only just begun, so it aims for more than they are doing now.
        if (preyBoosted && speed < wantedSpeed + 0.25) this.shriek(wantedSpeed + 0.5, 8, 8);
        else if (aligned && speed < wantedSpeed - 0.08 && this.shriekCooldown == 0) this.shriek(wantedSpeed + 0.1, 8, 8);

        this.steer(Vectors.normalizeOr(wanted, this.flight().forward()), 12, true, this.airbrake(speed, wantedSpeed + 0.03, ahead > 4 ? 0.07 : 0.03), wantedSpeed, true);
        this.wings = Wings.CHASE;
    }

    private double airbrake(double speed, double wanted, double strongest) {
        return speed <= wanted ? 0 : Math.min(strongest, (speed - wanted) / speed);
    }

    /**
     * The velocity that closes in at the given speed along a constant bearing. Matching the player's velocity and adding
     * a little towards them is an interception course, whatever way they fly.
     */
    private Vec3 chaseVelocity(PlayerFlight target, double closing) {
        Vec3 way = middle(this.prey).subtract(this.phantom.position());
        return target.velocity().add(Vectors.normalizeOr(way, Vec3.ZERO).scale(closing));
    }

    private void strike() {
        Player prey = this.prey;
        PlayerFlight target = PlayerFlight.of(prey);
        if (this.contact || this.stateTicks > 40 || this.drivenOff() || !target.airborne() || this.phantom.distanceTo(prey) > Config.strikeDistance() * 2.5) {
            this.peelOff(prey);
            return;
        }
        double distance = this.phantom.distanceTo(prey);
        this.closest = Math.min(this.closest, distance);
        if (this.closest < 3 && distance > this.closest + 2.5) {
            this.peelOff(prey);
            return;
        }
        Vec3 wanted = this.chaseVelocity(target, STRIKE_CLOSING);
        double brake = this.stateTicks < 4 ? 0 : this.airbrake(this.phantom.getDeltaMovement().length(), wanted.length(), 0.12);
        this.controls = new FlightModel.Controls(Vectors.normalizeOr(wanted, this.flight().forward()), Math.toRadians(25), false, brake, wanted.length(), true);
        this.wings = Wings.TUCK;
    }

    /** Banks away from a flying player, hit or miss, to line up again. */
    private void peelOff(Player prey) {
        this.strikeCooldown = STRIKE_COOLDOWN;
        Vec3 course = Vectors.normalizeOr(this.phantom.getDeltaMovement().multiply(1, 0, 1), this.flight().forward());
        this.exit = this.exitDirection(course, 0.6);
        this.boostOut = false;
        this.peelingOff = true;
        this.enter(State.BREAK_AWAY);
        this.breakAway();
    }

    private void landed() {
        this.enter(State.CIRCLE);
        this.attackDelay = this.pause();
    }

    // ---- Flying

    private void steer(Vec3 heading, double degrees, boolean flap) {
        this.steer(heading, degrees, flap, 0, 0, false);
    }

    /** Heads somewhere, going around anything in the way. */
    private void steer(Vec3 heading, double degrees, boolean flap, double brake, double hold, boolean aerobatic) {
        Vec3 position = this.phantom.position();
        double ahead = 4 + this.phantom.getDeltaMovement().length() * 9;
        if (this.detourTicks > 0) this.detourTicks--;
        else if ((this.phantom.tickCount & 1) == 0 && !(this.airspace.clear(position, heading, ahead) && this.airspace.clear(position, this.flight().forward(), ahead * 0.6))) {
            this.detour = this.airspace.openDirection(position, heading, ahead);
            this.detourTicks = 6;
        }
        if (this.detourTicks > 0) {
            heading = this.detour;
            degrees = Math.max(degrees, 18);
            aerobatic = true;
        }
        this.controls = new FlightModel.Controls(heading, Math.toRadians(degrees), flap, brake, hold, aerobatic);
    }

    /** Heads somewhere regardless of what is in the way. */
    private void aim(Vec3 heading, double degrees) {
        this.controls = new FlightModel.Controls(heading, Math.toRadians(degrees), false, 0, 0, true);
    }

    /** The only way to gain speed in a hurry, and the only time a phantom shrieks. */
    private void shriek(double speed, int ticks, float volume) {
        double strength = Math.max(0.2, Math.min(speed, Config.maxGlideSpeed()) - this.phantom.getDeltaMovement().length());
        this.flight().boost(speed, ticks);
        this.shriekCooldown = 14;
        this.ringsToSend = Mth.clamp((int) Math.round(strength * RINGS_PER_SPEED), 3, MAX_RINGS);
        if (!this.phantom.isSilent()) this.phantom.playSound(ApexPhantoms.SHRIEK.get(), volume, 0.95F + this.random.nextFloat() * 0.1F);
    }

    /** Moves the phantom. Runs right after {@link #think}, or alone once it has died. */
    public void fly() {
        Phantom phantom = this.phantom;
        FlightModel flight = this.flight();
        Vec3 velocity = phantom.getDeltaMovement();
        if (phantom.isDeadOrDying()) velocity = velocity.scale(0.98).add(0, -ElytraPhysics.GRAVITY, 0);
        else if (this.controls != null) velocity = flight.step(velocity, this.controls, phantom.getGravity());
        if (phantom.isInWater()) velocity = velocity.scale(0.85).add(0, 0.05, 0);
        else if (phantom.isInLava()) velocity = velocity.scale(0.6).add(0, 0.05, 0);

        phantom.setDeltaMovement(velocity);
        Vec3 before = phantom.position();
        phantom.move(MoverType.SELF, velocity);
        phantom.resetFallDistance();
        phantom.setYRot(Vectors.yRot(flight.forward()));
        phantom.setXRot(Vectors.xRot(flight.forward()));
        phantom.setYBodyRot(phantom.getYRot());
        phantom.setYHeadRot(phantom.getYRot());
        if (!phantom.isDeadOrDying()) this.touch(before);
    }

    /** Checks the whole path flown this tick, because at these speeds a phantom would otherwise pass through players. */
    private void touch(Vec3 before) {
        Player prey = this.prey;
        if (prey == null || this.contact || this.state != State.DIVE_BOMB && this.state != State.DIVE && this.state != State.STRIKE) return;
        Vec3 now = this.phantom.getBoundingBox().getCenter();
        Vec3 flown = this.phantom.position().subtract(before).subtract(prey.position().subtract(this.lastPreyPosition));
        AABB reach = prey.getBoundingBox().inflate(this.phantom.getBbWidth() * 0.5 + 0.25, this.phantom.getBbHeight() * 0.5 + 0.25, this.phantom.getBbWidth() * 0.5 + 0.25);
        if (!reach.contains(now) && reach.clip(now.subtract(flown), now).isEmpty()) return;

        this.contact = true;
        boolean hurt = this.phantom.doHurtTarget(prey);
        if (!this.phantom.isSilent()) this.phantom.level().levelEvent(1039, this.phantom.blockPosition(), 0);
        // Folds the wings but leaves nothing behind that would stop the player from opening them again.
        if (hurt && this.state == State.STRIKE && prey.isFallFlying()) prey.stopFallFlying();
    }

    private FlightModel flight() {
        if (this.flight == null) {
            this.flight = new FlightModel(this.phantom.getLookAngle());
            if (this.anchor == null) this.anchor = this.phantom.position().subtract(0, Config.circleHeight(), 0);
            // Spawns already flying, instead of dropping out of the air.
            if (this.phantom.getDeltaMovement().lengthSqr() < 0.01) this.phantom.setDeltaMovement(this.flight.forward().scale(FlightModel.CRUISE_SPEED));
        }
        return this.flight;
    }

    // ---- Everything else

    /** Tells everyone nearby how this phantom is flying. */
    public void broadcast() {
        if (this.phantom.isNoAi() || this.phantom.isPassenger() || this.flight == null) return;
        PacketDistributor.sendToPlayersTrackingEntity(this.phantom, new PhantomFlightPayload(this.phantom.getId(), this.phantom.position(),
                this.phantom.getDeltaMovement(), FlightModel.orientation(this.flight.forward(), this.flight.up()), this.wings, this.ringsToSend));
        this.ringsToSend = 0;
    }

    public void save(CompoundTag tag) {
        tag.putBoolean("ApexRevealed", this.revealed);
    }

    public void load(CompoundTag tag) {
        this.revealed = tag.getBoolean("ApexRevealed");
    }

    public State state() {
        return this.state;
    }

    @Nullable
    public Player prey() {
        return this.prey;
    }

    @Nullable
    public DiveCurve.Shape diveShape() {
        return this.state == State.DIVE && this.curve != null ? this.curve.shape() : null;
    }

    public Vec3 forward() {
        return this.flight().forward();
    }

    public Vec3 up() {
        return this.flight().up();
    }

    public boolean boosting() {
        return this.flight != null && this.flight.boosting();
    }
}
