package io.github.ashrielv.apexphantoms.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.ashrielv.apexphantoms.ApexPhantoms;
import io.github.ashrielv.apexphantoms.phathom.Phathom;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public final class PhathomRenderer extends MobRenderer<Phathom, PhathomModel> {
    private static final ResourceLocation TEXTURE = ApexPhantoms.id("textures/entity/phathom.png");

    public PhathomRenderer(EntityRendererProvider.Context context) {
        super(context, new PhathomModel(context.bakeLayer(PhathomModel.LAYER)), 0.6F);
        this.addLayer(new Eyes(this));
    }

    @Override
    public ResourceLocation getTextureLocation(Phathom phathom) {
        return TEXTURE;
    }

    @Override
    protected void setupRotations(Phathom phathom, PoseStack poses, float bob, float bodyYaw, float partialTick, float scale) {
        poses.translate(0, PhathomPose.GROUND, 0);
        poses.mulPose(phathom.pose().orientation(partialTick));
        if (phathom.deathTime > 0) poses.mulPose(Axis.ZP.rotationDegrees(170 * Mth.sqrt(Math.min(1, (phathom.deathTime + partialTick - 1) / 14))));
        poses.translate(0, -PhathomPose.GROUND, 0);
    }

    /** The phantom's own glowing eyes. */
    private static final class Eyes extends EyesLayer<Phathom, PhathomModel> {
        private static final RenderType GLOW = RenderType.eyes(ResourceLocation.withDefaultNamespace("textures/entity/phantom_eyes.png"));

        private Eyes(RenderLayerParent<Phathom, PhathomModel> parent) {
            super(parent);
        }

        @Override
        public RenderType renderType() {
            return GLOW;
        }
    }
}
