package io.github.ashrielv.apexphantoms.phathom;

import io.github.ashrielv.apexphantoms.flight.Vectors;
import io.github.ashrielv.apexphantoms.phathom.Phathom.Action;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Decides what a phathom does. It stalks its prey from walls and ceilings until it is noticed, gives itself away with a shriek,
 * then circles, rushes, pounces, springs back out of reach, and keeps returning to the walls.
 */
public final class PhathomBrain {
    public enum Mood { PROWL, STALK, FIGHT }

    static final double SENSE_RANGE = 48;
    private static final double FORGET_RANGE = 64;
    private static final double CAT_RANGE = 16;

    private static final int LONGEST_STALK = 700;
    private static final int STARE = 16;
    private static final double PERCH_HEIGHT = 7;
    private static final double PERSONAL_SPACE = 6;

    private static final double NEAREST_CIRCLE = 6.3, FURTHEST_CIRCLE = 10;
    private static final double DODGE_RANGE = 4.5;
    private static final double SWIPE_RANGE = 2.7;
    private static final double RUN = 2, PACE = 1.1;

    private static final int LONGEST_FAILURE = 40;
    private static final int LEAP_WINDUP = 4, POUNCE_WINDUP = 9, FLIP_WINDUP = 1;
    private static final int SWIPE_LENGTH = 15, SWIPE_LUNGE = 3, SWIPE_HIT = 7;
    private static final int SHRIEK_LENGTH = 28, SHRIEK_AIMED = 12, SHRIEK_FIRED = 16;
    private static final double SHRIEK_LEAD = 0.45;

    private final Phathom phathom;
    private final Perches perches;

    private Mood mood = Mood.PROWL;
    private int stalkLeft = LONGEST_STALK;
    private int stare = STARE;
    private float threat;

    private Leap leap;
    private boolean flip;
    private boolean pounce;
    private boolean bitten;
    private Vec3 aim = Vec3.ZERO;
    private SonicShriek shriek;

    private int restLeft;
    private int leapWait;
    private int searchWait;
    private int dodgeWait;
    private int attackWait = 40;
    private int shriekWait;
    private int pathWait;
    /** Ticks it has wanted to leap from where it hangs but could not. */
    private int failures;
    private int swipesLeft;
    private boolean rushing;
    private double circle = 8;
    private int circleSide = 1;
    private boolean sees;
    private boolean cat;
    private Vec3 lead;

    PhathomBrain(Phathom phathom) {
        this.phathom = phathom;
        this.perches = new Perches(phathom);
        this.leapWait = this.random().nextInt(20, 60);
    }

    public Mood mood() {
        return this.mood;
    }

    private RandomSource random() {
        return this.phathom.getRandom();
    }

    @Nullable
    private LivingEntity prey() {
        return this.phathom.getTarget();
    }

    // ---- Every tick

    void tick() {
        if (this.shriek != null && !this.shriek.tick()) this.shriek = null;
        this.threat = Math.max(0, this.threat - 0.01F);
        if (this.dodgeWait > 0) this.dodgeWait--;
        if (this.attackWait > 0) this.attackWait--;
        if (this.shriekWait > 0) this.shriekWait--;
        if (this.searchWait > 0) this.searchWait--;
        if (this.leapWait > 0) this.leapWait--;
        if (this.restLeft > 0) this.restLeft--;
        if (this.pathWait > 0) this.pathWait--;
        this.sense();
        this.look();
        if (this.phathom.hanging() && !this.phathom.touches(this.phathom.surface())) this.letGo();

        if (this.phathom.action() != Action.NONE) {
            this.continueAction();
            return;
        }
        if (!this.phathom.hanging() && !this.phathom.onGround() && !this.phathom.isInWater()) return;
        switch (this.mood) {
            case PROWL -> this.prowl();
            case STALK -> this.stalk(this.prey());
            case FIGHT -> this.fight(this.prey());
        }
    }

    private void sense() {
        LivingEntity prey = this.prey();
        if (prey != null && (!prey.isAlive() || !this.phathom.canAttack(prey) || prey.level() != this.phathom.level() || prey.distanceTo(this.phathom) > FORGET_RANGE)) {
            this.phathom.setTarget(null);
            prey = null;
        }
        if ((this.phathom.tickCount + this.phathom.getId()) % 10 == 0) {
            if (prey == null) {
                // It feels the sleepless through rock, so it does not need to see them.
                TargetingConditions awake = TargetingConditions.forCombat().range(SENSE_RANGE).ignoreLineOfSight();
                prey = this.phathom.level().getNearestPlayer(awake, this.phathom);
                this.phathom.setTarget(prey);
            }
            this.smellCats(prey);
        }
        this.sees = prey != null && this.perches.sees(this.phathom.getEyePosition(), prey.getEyePosition());
        if (prey == null) {
            this.mood = Mood.PROWL;
            this.rushing = false;
            this.stalkLeft = Math.min(LONGEST_STALK, this.stalkLeft + 1);
        } else if (this.mood == Mood.PROWL) {
            // Prey it only just lost gets no second surprise.
            this.mood = this.stalkLeft >= 300 ? Mood.STALK : Mood.FIGHT;
        }
    }

    /** Cats near it or near its prey keep it off, as they do phantoms. */
    private void smellCats(@Nullable LivingEntity prey) {
        List<Cat> cats = this.catsAround(this.phathom);
        if (cats.isEmpty() && prey != null) cats = this.catsAround(prey);
        if (!this.cat) cats.forEach(Cat::hiss);
        this.cat = !cats.isEmpty();
        if (this.cat) this.rushing = false;
    }

    private List<Cat> catsAround(LivingEntity middle) {
        return this.phathom.level().getEntitiesOfClass(Cat.class, middle.getBoundingBox().inflate(CAT_RANGE), EntitySelector.ENTITY_STILL_ALIVE);
    }

    /** The head follows the prey. When it hangs, so does the body. */
    private void look() {
        LivingEntity prey = this.prey();
        if (prey != null && (this.sees || !this.phathom.getNavigation().isInProgress())) this.phathom.getLookControl().setLookAt(prey, 40, 90);
        if (!this.phathom.hanging()) return;
        if (prey != null) this.turnTo(prey.position().subtract(this.phathom.position()), 12);
    }

    private void turnTo(Vec3 way, float most) {
        if (way.horizontalDistanceSqr() < 0.01) return;
        float yaw = Mth.approachDegrees(this.phathom.getYRot(), Vectors.yRot(way), most);
        this.phathom.setYRot(yaw);
        this.phathom.yBodyRot = yaw;
        if (this.phathom.hanging()) this.phathom.yHeadRot = yaw;
    }

    // ---- Moods

    private void prowl() {
        if (this.leapWait == 0 && this.restLeft == 0) {
            this.leapWait = this.random().nextInt(40, 220);
            if (this.leapTo(null, (at, surface) -> this.random().nextInt(20) + (surface == Direction.DOWN ? 0 : 8))) return;
        }
        if (this.phathom.hanging()) {
            if (this.restLeft == 0 && this.random().nextInt(200) == 0) this.letGo();
        } else if (this.phathom.getNavigation().isDone() && this.random().nextInt(80) == 0) {
            Vec3 place = LandRandomPos.getPos(this.phathom, 10, 7);
            if (place != null) this.phathom.getNavigation().moveTo(place.x, place.y, place.z, 1);
        }
    }

    /** Watches from above, moving from perch to perch, until the prey stares back or it has waited long enough. */
    private void stalk(LivingEntity prey) {
        this.stalkLeft--;
        this.stare = this.sees && staresAt(prey) ? Math.max(0, this.stare - 1) : Math.min(STARE, this.stare + 1);
        if (this.stalkLeft <= 0 || this.stare == 0) {
            this.reveal();
            return;
        }
        double distance = prey.distanceTo(this.phathom);
        if (!this.sees && distance > PERSONAL_SPACE || distance > 26) {
            this.approach(prey);
            return;
        }
        this.phathom.getNavigation().stop();
        boolean good = this.phathom.hanging() && distance > PERSONAL_SPACE && distance < 18 && this.phathom.getY() > prey.getY() + 2;
        boolean crowded = distance < PERSONAL_SPACE;
        if (crowded || !good && this.restLeft == 0 || this.leapWait == 0) {
            this.leapWait = this.random().nextInt(60, 200);
            if (!this.perchNear(prey, 11) && !this.phathom.hanging()) this.circle(prey);
        } else if (!this.phathom.hanging()) {
            this.circle(prey);
        }
    }

    private void reveal() {
        this.mood = Mood.FIGHT;
        this.stare = STARE;
        this.stalkLeft = 0;
        this.attackWait = Math.min(this.attackWait, 30);
        LivingEntity prey = this.prey();
        if (prey != null && this.sees && this.shriekWait == 0 && !this.cat && prey.distanceTo(this.phathom) < SonicShriek.RANGE) this.startShriek();
    }

    private void fight(LivingEntity prey) {
        double distance = prey.distanceTo(this.phathom);
        if (!this.sees) {
            this.rushing = false;
            this.approach(prey);
            return;
        }
        boolean brave = !this.cat;
        if (distance < DODGE_RANGE && this.dodgeWait == 0 && this.swipesLeft == 0 && (this.threat > 0.5F || this.random().nextFloat() < 0.3F) && this.dodge(prey)) return;

        if (brave && !this.rushing && this.shriekWait == 0 && distance > 5 && distance < SonicShriek.RANGE - 4 && this.restLeft == 0 && this.random().nextInt(20) == 0) {
            this.startShriek();
            return;
        }
        if (this.phathom.hanging()) {
            if (this.restLeft > 0) return;
            if (brave && this.attackWait == 0 && this.pounce(prey)) return;
            if (this.leapWait > 0 && distance > PERSONAL_SPACE && distance < 20) return;
            // Half the time it comes down to fight on the ground. If there is nowhere to go for long, it just drops.
            boolean down = this.random().nextBoolean();
            if (down ? this.descendNear(prey) : this.perchNear(prey, 9)) this.leapWait = this.random().nextInt(20, 60);
            else if (++this.failures > LONGEST_FAILURE) this.letGo();
            return;
        }

        if (this.leapWait == 0 && !this.rushing) {
            this.leapWait = this.random().nextInt(30, 300);
            if (this.perchNear(prey, 9)) {
                Vec3 away = this.phathom.position().subtract(prey.position()).multiply(1, 0, 1).normalize();
                if (distance < DODGE_RANGE && this.leap.velocity().multiply(1, 0, 1).normalize().dot(away) > 0.3) this.flipAway();
                return;
            }
        }
        if (brave && this.attackWait == 0 && !this.rushing && this.random().nextInt(25) == 0) {
            this.swipesLeft = this.random().nextIntBetweenInclusive(1, 2);
            if (distance > 5 && this.random().nextBoolean() && this.pounce(prey)) return;
            this.rushing = true;
        }
        if (this.rushing) this.rush(prey, distance);
        else this.circle(prey);
    }

    private void rush(LivingEntity prey, double distance) {
        if (this.swipesLeft <= 0) {
            this.endAttack();
        } else if (distance <= SWIPE_RANGE) {
            this.phathom.getNavigation().stop();
            this.swipesLeft--;
            this.bitten = false;
            this.phathom.act(Action.SWIPE, SWIPE_LENGTH);
        } else if (this.pathWait == 0) {
            this.pathWait = 5;
            // Out of reach on foot, so it jumps, or gives up on this one.
            if (!this.phathom.getNavigation().moveTo(prey, RUN) || !this.reaches(prey)) {
                if (!this.pounce(prey)) this.endAttack();
            }
        }
    }

    private boolean reaches(LivingEntity prey) {
        Path path = this.phathom.getNavigation().getPath();
        return path != null && (path.canReach() || path.getEndNode() != null && path.getEndNode().asBlockPos().distToCenterSqr(prey.position()) < 6);
    }

    private void endAttack() {
        this.rushing = false;
        this.swipesLeft = 0;
        this.attackWait = this.random().nextInt(80, 160);
        this.circle = Mth.lerp(this.random().nextDouble(), NEAREST_CIRCLE, FURTHEST_CIRCLE);
        if (this.leapWait > 60) this.leapWait = this.random().nextInt(20, 60);
    }

    /** Sidesteps around the prey while facing it. */
    private void circle(LivingEntity prey) {
        if (this.random().nextInt(120) == 0 || this.phathom.horizontalCollision) this.circleSide = -this.circleSide;
        double distance = prey.distanceTo(this.phathom);
        if (distance > this.circle + 5) {
            if (this.pathWait == 0) {
                this.pathWait = 10;
                this.phathom.getNavigation().moveTo(prey, RUN);
            }
            return;
        }
        this.phathom.getNavigation().stop();
        float forward = distance > this.circle + 0.5 ? 0.6F : distance < this.circle - 0.5 ? -0.8F : 0;
        ((CircleMoveControl) this.phathom.getMoveControl()).circle(forward, this.circleSide, distance < PERSONAL_SPACE ? 1.5 * PACE : PACE);
        this.turnTo(prey.position().subtract(this.phathom.position()), 30);
    }

    /** Out of sight, it follows the way a walker would take, but in leaps where the cave allows. */
    private void approach(LivingEntity prey) {
        if (this.pathWait == 0) {
            this.pathWait = 20;
            Path path = this.phathom.getNavigation().createPath(prey, 1);
            this.lead = path == null ? null : this.furthestVisible(path);
            if (!this.phathom.hanging() && path != null) this.phathom.getNavigation().moveTo(path, RUN);
        }
        if (this.restLeft > 0 || this.searchWait > 0) return;
        Vec3 goal = this.lead != null ? this.lead : prey.getEyePosition();
        double left = goal.distanceTo(this.phathom.position());
        if (left > 6 && this.leapTo(null, (at, surface) -> {
            double gain = left - at.distanceTo(goal);
            return gain < 3 ? Double.NEGATIVE_INFINITY : gain + (surface == Direction.DOWN ? 0 : 3) + this.random().nextInt(3);
        })) return;
        if (this.phathom.hanging()) this.letGo();
        else if (this.lead == null && this.phathom.getNavigation().isDone()) this.prowl();
    }

    @Nullable
    private Vec3 furthestVisible(Path path) {
        Vec3 eye = this.phathom.getEyePosition();
        for (int i = Math.min(path.getNodeCount() - 1, 40); i > 3; i -= 3) {
            Vec3 node = path.getNodePos(i).getCenter();
            if (node.distanceTo(eye) < 26 && this.perches.sees(eye, node)) return node;
        }
        return null;
    }

    private boolean staresAt(LivingEntity prey) {
        Vec3 way = this.phathom.getEyePosition().subtract(prey.getEyePosition()).normalize();
        return prey.getViewVector(1).dot(way) > 0.9;
    }

    // ---- Leaping

    private boolean perchNear(LivingEntity prey, double distance) {
        Vec3 eyes = prey.getEyePosition();
        return this.leapTo(eyes, (at, surface) -> {
            double away = at.distanceTo(prey.position());
            if (away < PERSONAL_SPACE) return Double.NEGATIVE_INFINITY;
            double score = Math.min(at.y - prey.getY(), PERCH_HEIGHT) - 1.2 * Math.abs(away - distance) + this.random().nextInt(8);
            if (surface != Direction.DOWN) score += 8;
            if (this.perches.sees(at.add(0, 0.5, 0), eyes)) score += 8;
            return score;
        });
    }

    private boolean descendNear(LivingEntity prey) {
        return this.leapTo(prey.getEyePosition(), (at, surface) -> surface != Direction.DOWN || at.distanceTo(prey.position()) < 4 ? Double.NEGATIVE_INFINITY
                : -Math.abs(at.distanceTo(prey.position()) - this.circle) + this.random().nextInt(4));
    }

    private boolean leapTo(@Nullable Vec3 around, Perches.Judge judge) {
        if (this.searchWait > 0) return false;
        Leap found = this.perches.find(around, judge);
        if (found == null) {
            this.searchWait = 15;
            return false;
        }
        this.crouch(found, LEAP_WINDUP);
        return true;
    }

    private void crouch(Leap leap, int windup) {
        this.leap = leap;
        this.failures = 0;
        this.flip = false;
        this.pounce = false;
        this.phathom.getNavigation().stop();
        this.phathom.act(Action.CROUCH, windup);
    }

    private boolean pounce(LivingEntity prey) {
        if (this.cat || prey.distanceTo(this.phathom) > 22) return false;
        Leap found = Leap.plan(this.phathom, prey.position(), Direction.DOWN);
        if (found == null) return false;
        this.crouch(found, POUNCE_WINDUP);
        this.pounce = true;
        return true;
    }

    /** Springs backwards, over itself, out of reach. */
    private boolean dodge(LivingEntity prey) {
        if (this.searchWait > 0) return false;
        Vec3 away = Vectors.normalizeOr(this.phathom.position().subtract(prey.position()).multiply(1, 0, 1), Vec3.directionFromRotation(0, this.phathom.getYRot()).scale(-1));
        Vec3 from = this.phathom.position();
        Leap found = this.perches.find(null, (at, surface) -> {
            Vec3 way = at.subtract(from);
            double gain = way.dot(away);
            if (gain < 3 || at.distanceTo(prey.position()) < PERSONAL_SPACE) return Double.NEGATIVE_INFINITY;
            return -Math.abs(way.length() - 8) + 4 * gain / way.length() + (surface == Direction.DOWN ? 0 : 2) + this.random().nextInt(3);
        });
        if (found == null) {
            this.searchWait = 8;
            return false;
        }
        this.crouch(found, FLIP_WINDUP);
        this.flipAway();
        return true;
    }

    /** Turns the leap it is about to make into a backflip. */
    private void flipAway() {
        this.flip = true;
        this.rushing = false;
        this.dodgeWait = this.random().nextInt(100, 180);
        this.threat = 0;
    }

    private void launch() {
        LivingEntity prey = this.prey();
        if (this.pounce) {
            // It jumps to where the prey will be, and cannot change its mind on the way.
            Leap last = this.leap;
            this.leap = prey == null ? null : Leap.plan(this.phathom, prey.position().add(prey.getKnownMovement().multiply(1, 0, 1).scale(last.ticks() * 0.5)), Direction.DOWN);
            if (this.leap == null && prey != null) this.leap = Leap.plan(this.phathom, prey.position(), Direction.DOWN);
            if (this.leap == null) {
                this.phathom.act(Action.NONE, 0);
                this.endAttack();
                return;
            }
            this.bitten = false;
        }
        this.phathom.hangFrom(Direction.DOWN);
        this.phathom.setLanding(this.leap.surface());
        this.phathom.setOnGround(false);
        this.phathom.setDeltaMovement(this.leap.velocity());
        this.phathom.act(this.flip ? Action.FLIP : Action.LEAP, this.leap.ticks());
        this.phathom.playSound(PhathomContent.LEAP_SOUND.get(), 0.7F, 0.9F + this.random().nextFloat() * 0.2F);
        if (!this.flip) this.turnTo(this.leap.velocity(), 360);
    }

    /** One tick in the air. */
    void fly() {
        Vec3 velocity = this.phathom.getDeltaMovement();
        this.phathom.move(MoverType.SELF, velocity);
        this.phathom.resetFallDistance();
        if (this.pounce && !this.bitten) this.bite();
        boolean arrived = this.phathom.actionTicks() >= this.leap.ticks() - 1;
        if (this.phathom.horizontalCollision || this.phathom.verticalCollision) {
            this.land(velocity);
        } else if (arrived && this.leap.surface() != Direction.DOWN && this.phathom.touches(this.leap.surface())) {
            this.land(velocity);
        } else if (this.phathom.isInWater() || this.phathom.isInLava()) {
            this.finishLeap();
        } else {
            this.phathom.setDeltaMovement(velocity.add(0, -Leap.GRAVITY, 0));
        }
    }

    private void bite() {
        LivingEntity prey = this.prey();
        if (prey == null || !this.phathom.getBoundingBox().inflate(0.35).intersects(prey.getBoundingBox())) return;
        this.bitten = true;
        this.swipesLeft = 0;
        this.phathom.doHurtTarget(prey);
    }

    private void land(Vec3 velocity) {
        Direction planned = this.leap.surface();
        Direction surface = this.phathom.onGround() ? Direction.DOWN : this.phathom.touches(planned) && planned != Direction.DOWN ? planned : this.nearestSurface(velocity);
        if (surface == null) {
            // It clipped a corner. It falls from there.
            this.finishLeap();
            this.phathom.setDeltaMovement(this.phathom.getDeltaMovement().scale(0.5));
            return;
        }
        this.phathom.hangFrom(surface);
        this.phathom.setLanding(surface);
        this.phathom.playSound(SoundEvents.PHANTOM_FLAP, 0.6F, 0.7F + this.random().nextFloat() * 0.1F);
        this.finishLeap();
        this.phathom.setDeltaMovement(Vec3.ZERO);
        this.restLeft = this.mood == Mood.FIGHT ? this.random().nextInt(14, 40) : this.random().nextInt(30, 90);
        // In a fight a perch is only a stop on the way.
        if (this.mood == Mood.FIGHT && this.phathom.hanging()) this.leapWait = Math.min(this.leapWait, this.restLeft + this.random().nextInt(30));
    }

    @Nullable
    private Direction nearestSurface(Vec3 velocity) {
        Direction best = null;
        double most = -2;
        for (Direction direction : Direction.values()) {
            double facing = velocity.normalize().dot(Vec3.atLowerCornerOf(direction.getNormal()));
            if (facing > most && this.phathom.touches(direction)) {
                most = facing;
                best = direction;
            }
        }
        return best;
    }

    private void finishLeap() {
        boolean missed = this.pounce && !this.bitten;
        boolean pounced = this.pounce;
        this.leap = null;
        this.pounce = false;
        this.flip = false;
        this.phathom.act(Action.NONE, 0);
        if (!pounced) return;
        LivingEntity prey = this.prey();
        if (missed && prey != null && this.sees && !this.phathom.hanging() && prey.distanceTo(this.phathom) < 3.7) {
            this.rushing = true;
            this.swipesLeft = 1;
        } else {
            this.endAttack();
        }
    }

    private void letGo() {
        this.phathom.hangFrom(Direction.DOWN);
        this.failures = 0;
        this.restLeft = 0;
    }

    // ---- Things it does in place

    private void startShriek() {
        this.phathom.getNavigation().stop();
        this.shriekWait = this.random().nextInt(160, 320);
        this.phathom.act(Action.SHRIEK, SHRIEK_LENGTH);
    }

    private void continueAction() {
        LivingEntity prey = this.prey();
        int tick = this.phathom.actionTicks();
        switch (this.phathom.action()) {
            case CROUCH -> {
                if (prey != null && !this.phathom.hanging()) this.turnTo((this.flip || this.pounce ? prey.position() : this.leap.landing()).subtract(this.phathom.position()), 45);
                if (this.leap == null) this.phathom.act(Action.NONE, 0);
                else if (tick >= this.phathom.actionLength()) this.launch();
            }
            case LEAP, FLIP -> {
                if (this.leap == null || tick > this.leap.ticks() + 60) this.finishLeap();
            }
            case SWIPE -> this.swipe(prey, tick);
            case SHRIEK -> this.shriek(prey, tick);
            default -> {
            }
        }
    }

    private void swipe(@Nullable LivingEntity prey, int tick) {
        if (prey != null && tick < SWIPE_HIT) this.turnTo(prey.position().subtract(this.phathom.position()), 25);
        Vec3 forward = Vec3.directionFromRotation(0, this.phathom.getYRot());
        if (tick == SWIPE_LUNGE) {
            this.phathom.playSound(PhathomContent.LEAP_SOUND.get(), 0.6F, 1.3F);
            double reach = prey == null ? 1 : Mth.clamp(prey.distanceTo(this.phathom) - 0.8, 0, 2);
            this.phathom.setDeltaMovement(this.phathom.getDeltaMovement().add(forward.scale(0.32 * reach)));
        }
        if (prey != null && !this.bitten && tick >= SWIPE_HIT && tick <= SWIPE_HIT + 2 && this.phathom.getBoundingBox().inflate(0.9, 0.6, 0.9).intersects(prey.getBoundingBox())
                && Vectors.normalizeOr(prey.position().subtract(this.phathom.position()).multiply(1, 0, 1), forward).dot(forward) > 0.2) {
            this.bitten = true;
            this.phathom.doHurtTarget(prey);
        }
        if (tick < SWIPE_LENGTH) return;
        this.phathom.act(Action.NONE, 0);
        if (this.swipesLeft <= 0) this.endAttack();
    }

    /**
     * It aims, holds still for a moment, then lets go. That moment is the time to step aside: it aims only part of the way ahead of
     * whoever is moving, so a stroll does not help but a sprint does, and so does turning around.
     */
    private void shriek(@Nullable LivingEntity prey, int tick) {
        Vec3 mouth = this.phathom.getEyePosition();
        if (prey != null && tick <= SHRIEK_AIMED) {
            double wait = SHRIEK_FIRED - SHRIEK_AIMED + prey.distanceTo(this.phathom) / SonicShriek.SPEED;
            Vec3 ahead = prey.getKnownMovement().multiply(1, 0, 1).scale(wait * SHRIEK_LEAD);
            this.aim = Vectors.normalizeOr(prey.getBoundingBox().getCenter().add(ahead).subtract(mouth), this.phathom.getLookAngle());
        }
        if (!this.phathom.hanging()) this.turnTo(this.aim, 30);
        if (tick == SHRIEK_FIRED && this.aim.lengthSqr() > 0) {
            this.phathom.playSound(PhathomContent.SHRIEK_SOUND.get(), 3, 0.95F + this.random().nextFloat() * 0.1F);
            this.shriek = new SonicShriek(this.phathom, mouth.add(this.aim.scale(0.7)), this.aim);
        }
        if (tick >= SHRIEK_LENGTH) this.phathom.act(Action.NONE, 0);
    }

    // ---- Being hurt

    void onHurt(DamageSource source, float amount) {
        this.threat = Math.min(1, this.threat + amount * 0.1F);
        this.stalkLeft = 0;
        if (source.getEntity() instanceof LivingEntity attacker && this.prey() == null && this.phathom.canAttack(attacker)) this.phathom.setTarget(attacker);
        // Nothing stays where it was just hit.
        if (this.phathom.hanging()) {
            this.restLeft = Math.min(this.restLeft, 3);
            this.leapWait = 0;
        }
    }

    // ---- Saving

    void save(CompoundTag tag) {
        tag.putInt("StalkLeft", this.stalkLeft);
    }

    void load(CompoundTag tag) {
        if (tag.contains("StalkLeft")) this.stalkLeft = tag.getInt("StalkLeft");
    }
}
