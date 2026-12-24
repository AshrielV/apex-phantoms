package io.github.ashrielv.apexphantoms.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.ashrielv.apexphantoms.ApexPhantom;
import io.github.ashrielv.apexphantoms.ai.IdleMoveControl;
import io.github.ashrielv.apexphantoms.ai.PhantomBrain;
import io.github.ashrielv.apexphantoms.client.PhantomPose;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Swaps the vanilla phantom's goals, movement and sounds for the brain, its flight model and the client pose. */
@Mixin(Phantom.class)
abstract class PhantomMixin extends FlyingMob implements ApexPhantom {
    @Unique
    private PhantomBrain apex$brain;
    @Unique
    private PhantomPose apex$pose;

    private PhantomMixin(EntityType<? extends FlyingMob> type, Level level) {
        super(type, level);
    }

    @Override
    public PhantomBrain apex$brain() {
        if (this.apex$brain == null) this.apex$brain = new PhantomBrain((Phantom) (Object) this);
        return this.apex$brain;
    }

    @Override
    public PhantomPose apex$pose() {
        if (this.apex$pose == null) this.apex$pose = new PhantomPose();
        return this.apex$pose;
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void apex$releaseControls(CallbackInfo callback) {
        this.moveControl = new IdleMoveControl(this);
    }

    @Inject(method = "registerGoals", at = @At("HEAD"), cancellable = true)
    private void apex$noGoals(CallbackInfo callback) {
        callback.cancel();
    }

    @Inject(method = "customServerAiStep", at = @At("TAIL"))
    private void apex$think(CallbackInfo callback) {
        this.apex$brain().think();
    }

    @Override
    public void travel(Vec3 input) {
        if (this.isControlledByLocalInstance()) this.apex$brain().fly();
        this.calculateEntityAnimation(false);
    }

    /** The pose takes over vanilla's wingtip particles, which know nothing of roll. Its wing sounds go, too: phantoms glide in silence. */
    @ModifyExpressionValue(method = "tick", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Level;isClientSide:Z"))
    private boolean apex$noVanillaEffects(boolean client) {
        return false;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void apex$tick(CallbackInfo callback) {
        if (this.level().isClientSide) this.apex$pose().tick((Phantom) (Object) this);
        else if (!this.isRemoved()) this.apex$brain().broadcast();
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (!this.apex$pose().live()) super.lerpTo(x, y, z, yRot, xRot, steps);
    }

    /** The wings reach far out of the hitbox. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(this.getBbWidth() * 2);
    }

    /** Phantoms shriek to boost and at no other time. */
    @Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
    private void apex$noAmbientSound(CallbackInfoReturnable<SoundEvent> callback) {
        callback.setReturnValue(null);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void apex$save(CompoundTag tag, CallbackInfo callback) {
        this.apex$brain().save(tag);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void apex$load(CompoundTag tag, CallbackInfo callback) {
        this.apex$brain().load(tag);
    }
}
