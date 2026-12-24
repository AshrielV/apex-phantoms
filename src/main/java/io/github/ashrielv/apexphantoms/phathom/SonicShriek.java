package io.github.ashrielv.apexphantoms.phathom;

import io.github.ashrielv.apexphantoms.ApexPhantoms;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/** A shriek on its way. It flies straight, leaves a sonic ring every tick, stops at walls, and makes players woozy instead of hurting them. */
final class SonicShriek {
    static final double RANGE = 26;
    static final double SPEED = 1.3;
    private static final double RADIUS = 0.8;
    private static final int SHORTEST = 80, LONGEST = 160;

    private final Phathom source;
    private final Vec3 direction;
    private final Set<ServerPlayer> hit = new HashSet<>();
    private Vec3 position;
    private double travelled;

    SonicShriek(Phathom source, Vec3 position, Vec3 direction) {
        this.source = source;
        this.position = position;
        this.direction = direction;
    }

    /** Returns false once it is over. */
    boolean tick() {
        ServerLevel level = this.source.serverLevel();
        Vec3 next = this.position.add(this.direction.scale(SPEED));
        HitResult wall = level.clip(new ClipContext(this.position, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.source));
        boolean blocked = wall.getType() != HitResult.Type.MISS;
        if (blocked) next = wall.getLocation();
        level.sendParticles(ApexPhantoms.SONIC_RING.get(), this.position.x, this.position.y, this.position.z, 0,
                this.direction.x * RADIUS, this.direction.y * RADIUS, this.direction.z * RADIUS, 1);
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || player.isCreative() || !player.isAlive() || this.hit.contains(player)) continue;
            AABB reach = player.getBoundingBox().inflate(RADIUS);
            if (!reach.contains(this.position) && reach.clip(this.position, next).isEmpty()) continue;
            this.hit.add(player);
            player.addEffect(new MobEffectInstance(PhathomContent.WOOZY, this.source.getRandom().nextIntBetweenInclusive(SHORTEST, LONGEST)), this.source);
        }
        this.position = next;
        this.travelled += SPEED;
        return !blocked && this.travelled < RANGE;
    }
}
