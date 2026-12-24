package io.github.ashrielv.apexphantoms.phathom;

import io.github.ashrielv.apexphantoms.client.PhathomPose;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The phantom of the caves: it walks on its split wings, leaps between walls and ceilings, and hangs from them. */
public final class Phathom extends Monster {
    /** What the body is busy with. Everything else is standing, walking or hanging. */
    public enum Action {
        NONE, CROUCH, LEAP, FLIP, SWIPE, SHRIEK;

        private static final Action[] VALUES = values();

        public boolean flying() {
            return this == LEAP || this == FLIP;
        }
    }

    /** The side the surface it holds on to is on. Down is the ordinary ground. */
    private static final EntityDataAccessor<Direction> SURFACE = SynchedEntityData.defineId(Phathom.class, EntityDataSerializers.DIRECTION);
    /** Where the current leap ends, so the body can turn its claws there in time. */
    private static final EntityDataAccessor<Direction> LANDING = SynchedEntityData.defineId(Phathom.class, EntityDataSerializers.DIRECTION);
    /** Action, its length in ticks, and a counter that makes a repeated action a new value. */
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(Phathom.class, EntityDataSerializers.INT);

    private final PhathomBrain brain;
    private PhathomPose pose;
    private int actionTicks;

    public Phathom(EntityType<? extends Phathom> type, Level level) {
        super(type, level);
        this.xpReward = 5;
        this.moveControl = new CircleMoveControl(this);
        this.brain = new PhathomBrain(this);
    }

    /**
     * The same health and damage as a phantom that spawned naturally. Phantoms look like they deal 6 plus their size, but that is only set
     * when the size changes, and theirs starts and stays at 0. So they keep the 2 every monster starts with.
     */
    public static AttributeSupplier.Builder attributes() {
        return createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.FOLLOW_RANGE, PhathomBrain.SENSE_RANGE)
                .add(Attributes.STEP_HEIGHT, 1);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SURFACE, Direction.DOWN);
        builder.define(LANDING, Direction.DOWN);
        builder.define(ACTION, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (ACTION.equals(key)) this.actionTicks = 0;
    }

    public PhathomBrain brain() {
        return this.brain;
    }

    /** Client only. */
    public PhathomPose pose() {
        if (this.pose == null) this.pose = new PhathomPose();
        return this.pose;
    }

    // ---- What the body is doing

    public Action action() {
        return Action.VALUES[this.entityData.get(ACTION) & 15];
    }

    public int actionLength() {
        return this.entityData.get(ACTION) >> 4 & 0xFFF;
    }

    public int actionTicks() {
        return this.actionTicks;
    }

    void act(Action action, int length) {
        int count = (this.entityData.get(ACTION) >>> 16) + 1;
        this.entityData.set(ACTION, (count & 0x7FFF) << 16 | Math.min(length, 0xFFF) << 4 | action.ordinal());
        this.actionTicks = 0;
    }

    public Direction surface() {
        return this.entityData.get(SURFACE);
    }

    public Direction landing() {
        return this.entityData.get(LANDING);
    }

    void setLanding(Direction direction) {
        this.entityData.set(LANDING, direction);
    }

    public boolean hanging() {
        return this.surface() != Direction.DOWN;
    }

    void hangFrom(Direction direction) {
        this.entityData.set(SURFACE, direction);
        if (direction == Direction.DOWN) return;
        this.setDeltaMovement(Vec3.ZERO);
        this.getNavigation().stop();
    }

    /** Whether there is something to hold on to on that side. */
    boolean touches(Direction direction) {
        AABB box = this.getBoundingBox().deflate(0.05).move(Vec3.atLowerCornerOf(direction.getNormal()).scale(0.2));
        return !this.level().noCollision(this, box);
    }

    public Vec3 center() {
        return this.position().add(0, this.getBbHeight() * 0.5, 0);
    }

    // ---- Ticking

    @Override
    public void tick() {
        super.tick();
        this.actionTicks++;
        if (this.level().isClientSide) this.pose().tick(this);
    }

    @Override
    public void aiStep() {
        if (this.isAlive() && this.isSunBurnTick()) this.igniteForSeconds(8);
        super.aiStep();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        this.brain.tick();
    }

    @Override
    public void travel(Vec3 input) {
        if (this.level().isClientSide || !this.isEffectiveAi()) {
            super.travel(input);
        } else if (this.hanging()) {
            this.setDeltaMovement(Vec3.ZERO);
            this.calculateEntityAnimation(false);
        } else if (this.action().flying()) {
            this.brain.fly();
            this.calculateEntityAnimation(false);
        } else {
            super.travel(input);
        }
    }

    @Override
    public boolean onClimbable() {
        return false;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
    }

    @Override
    public boolean isPushable() {
        return !this.hanging() && super.isPushable();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !this.level().isClientSide) this.brain.onHurt(source, amount);
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (this.level().isClientSide) return;
        this.hangFrom(Direction.DOWN);
        this.act(Action.NONE, 0);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        boolean hurt = super.doHurtTarget(target);
        if (hurt) this.playSound(SoundEvents.PHANTOM_BITE, 1, 0.9F + this.random.nextFloat() * 0.2F);
        return hurt;
    }

    // ---- The rest is what phantoms do

    /** Whatever phantoms drop, including changes made by data packs. */
    @Override
    protected ResourceKey<LootTable> getDefaultLootTable() {
        return EntityType.PHANTOM.getDefaultLootTable();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return PhathomContent.HURT_SOUND.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return PhathomContent.DEATH_SOUND.get();
    }

    /** It makes no noise until it shrieks, bites or is hurt. */
    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return this.getBoundingBox().inflate(1.2);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Surface", this.surface().getSerializedName());
        this.brain.save(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        Direction surface = Direction.byName(tag.getString("Surface"));
        if (surface != null) this.hangFrom(surface);
        this.brain.load(tag);
    }

    ServerLevel serverLevel() {
        return (ServerLevel) this.level();
    }
}
