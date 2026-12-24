package io.github.ashrielv.apexphantoms.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.ashrielv.apexphantoms.ApexPhantom;
import net.minecraft.client.renderer.entity.PhantomRenderer;
import net.minecraft.world.entity.monster.Phantom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla turns the model by yaw and pitch. This uses the full orientation, so any attitude works. */
@Mixin(PhantomRenderer.class)
abstract class PhantomRendererMixin {
    @Inject(method = "setupRotations(Lnet/minecraft/world/entity/monster/Phantom;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V", at = @At("HEAD"), cancellable = true)
    private void apex$orient(Phantom phantom, PoseStack poses, float bob, float bodyYaw, float partialTick, float scale, CallbackInfo callback) {
        callback.cancel();
        float middle = phantom.getBbHeight() * 0.5F / scale;
        poses.translate(0, middle, 0);
        poses.mulPose(((ApexPhantom) phantom).apex$pose().orientation(partialTick));
        // A dead phantom tumbles out of the sky.
        if (phantom.deathTime > 0) poses.mulPose(Axis.ZP.rotationDegrees((phantom.deathTime + partialTick - 1) * 24));
        poses.translate(0, -middle, 0);
    }
}
