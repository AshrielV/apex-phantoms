package io.github.ashrielv.apexphantoms.mixin;

import io.github.ashrielv.apexphantoms.ApexPhantom;
import io.github.ashrielv.apexphantoms.client.PhantomPose;
import net.minecraft.client.model.PhantomModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Phantom;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Wings that beat, hold, sweep back and twist with the flight, and a head and tail that lead and trail every turn. */
@Mixin(PhantomModel.class)
abstract class PhantomModelMixin {
    @Shadow
    @Final
    private ModelPart root;
    @Shadow
    @Final
    private ModelPart leftWingBase;
    @Shadow
    @Final
    private ModelPart leftWingTip;
    @Shadow
    @Final
    private ModelPart rightWingBase;
    @Shadow
    @Final
    private ModelPart rightWingTip;
    @Shadow
    @Final
    private ModelPart tailBase;
    @Shadow
    @Final
    private ModelPart tailTip;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/monster/Phantom;FFFFF)V", at = @At("HEAD"), cancellable = true)
    private void apex$fly(Phantom phantom, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo callback) {
        callback.cancel();
        PhantomPose pose = ((ApexPhantom) phantom).apex$pose();
        float partialTick = ageInTicks - phantom.tickCount;
        float phase = pose.phase(partialTick) + phantom.getUniqueFlapTickOffset();
        float flap = pose.flap(partialTick), sweep = pose.sweep(partialTick), kick = pose.kick(partialTick);
        Vector3f turn = pose.turn(partialTick);

        // Positive lowers the wing. The tip lags behind the base, and a shriek slams both down.
        float base = (Mth.cos(phase) * 18 * flap - 5 * (1 - sweep) + kick * 38) * Mth.DEG_TO_RAD;
        float tip = (Mth.cos(phase - 0.6F) * 20 * flap + 6 * sweep + kick * 30) * Mth.DEG_TO_RAD;
        float twist = turn.z * 1.6F;
        this.leftWingBase.zRot = base;
        this.leftWingTip.zRot = tip;
        this.rightWingBase.zRot = -base;
        this.rightWingTip.zRot = -tip;
        this.leftWingBase.yRot = -sweep * 0.55F;
        this.leftWingTip.yRot = -sweep * 0.6F;
        this.rightWingBase.yRot = sweep * 0.55F;
        this.rightWingTip.yRot = sweep * 0.6F;
        this.leftWingBase.xRot = twist;
        this.rightWingBase.xRot = -twist;

        float sway = Mth.cos(phase * 2 + 0.5F) * 5 * flap * Mth.DEG_TO_RAD;
        this.tailBase.xRot = -5 * Mth.DEG_TO_RAD - sway + turn.x * 1.2F;
        this.tailTip.xRot = -5 * Mth.DEG_TO_RAD - sway + turn.x * 1.5F;
        this.tailBase.yRot = turn.y * 1.2F;
        this.tailTip.yRot = turn.y * 1.5F;

        ModelPart head = this.root.getChild("body").getChild("head");
        head.xRot = 0.2F - turn.x * 1.5F - kick * 0.35F;
        head.yRot = -turn.y * 1.5F;
    }
}
