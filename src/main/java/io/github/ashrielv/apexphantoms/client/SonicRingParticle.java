package io.github.ashrielv.apexphantoms.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.HugeExplosionParticle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The warden's sonic boom, standing upright on a flight path instead of facing the camera. */
public final class SonicRingParticle extends HugeExplosionParticle {
    private final Quaternionf front;
    private final Quaternionf back;

    private SonicRingParticle(ClientLevel level, double x, double y, double z, Vector3f facing, SpriteSet sprites) {
        super(level, x, y, z, 0, sprites);
        float scale = facing.length();
        this.lifetime = 16;
        this.quadSize = 1.5F * (scale < 1.0E-3F ? 1 : scale);
        this.front = scale < 1.0E-3F ? new Quaternionf() : new Quaternionf().rotationTo(new Vector3f(0, 0, 1), facing.normalize());
        this.back = new Quaternionf(this.front).rotateY(Mth.PI);
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        this.renderRotatedQuad(buffer, camera, this.front, partialTick);
        this.renderRotatedQuad(buffer, camera, this.back, partialTick);
    }

    public static ParticleProvider<SimpleParticleType> provider(SpriteSet sprites) {
        return (type, level, x, y, z, dx, dy, dz) -> new SonicRingParticle(level, x, y, z, new Vector3f((float) dx, (float) dy, (float) dz), sprites);
    }
}
