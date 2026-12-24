package io.github.ashrielv.apexphantoms.phathom;

import io.github.ashrielv.apexphantoms.ApexPhantoms;
import io.github.ashrielv.apexphantoms.mixin.LivingEntityAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.ArmorHurtEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A phathom's shriek on its way. It flies straight, leaves a sonic ring every tick, stops at walls and shields, and makes players woozy
 * instead of hurting them. It is a projectile that hits like any other, so whatever parries projectiles can send it back.
 */
public final class SonicShriek extends Projectile {
    static final double RANGE = 26;
    static final double SPEED = 1.3;
    private static final double RADIUS = 0.8;
    private static final int SHORTEST = 80, LONGEST = 160;
    /**
     * The game drops a hit on a player that does no damage at all before shields and other mods hear of it. So this one claims to do a
     * little, and {@link #harmless} takes that away once everybody has had their say.
     */
    private static final float TOUCH = 0.01F;
    /** Whoever is being hit right now. Only the server's thread gets here. */
    @Nullable
    private static LivingEntity touching;

    private final Set<Entity> passed = new HashSet<>();
    private double travelled;

    public SonicShriek(EntityType<? extends SonicShriek> type, Level level) {
        super(type, level);
    }

    public SonicShriek(LivingEntity source, Vec3 from, Vec3 direction) {
        this(PhathomContent.SHRIEK.get(), source.level());
        this.setOwner(source);
        this.setPos(from);
        this.shoot(direction.x, direction.y, direction.z, (float) SPEED, 0);
    }

    static void register(IEventBus gameBus) {
        gameBus.addListener(EventPriority.LOWEST, SonicShriek::harmless);
        gameBus.addListener(EventPriority.LOWEST, SonicShriek::noMercy);
        gameBus.addListener(SonicShriek::spareArmor);
    }

    private static void harmless(LivingDamageEvent.Pre event) {
        if (event.getSource().getDirectEntity() instanceof SonicShriek) event.setNewDamage(0);
    }

    /** A hit that does nothing must not protect from the next one, nor take away the protection a real one has left. */
    private static void noMercy(LivingIncomingDamageEvent event) {
        if (event.getSource().getDirectEntity() instanceof SonicShriek) event.setInvulnerabilityTicks(event.getEntity().invulnerableTime);
    }

    /** The tag for damage that bypasses armor would do this as well, but it lets damage through shields, too. */
    private static void spareArmor(ArmorHurtEvent event) {
        if (event.getEntity() == touching) event.setCanceled(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 from = this.position(), motion = this.getDeltaMovement(), to = from.add(motion);
        if (!(this.level() instanceof ServerLevel level)) {
            this.setPos(to);
            return;
        }
        HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean blocked = wall.getType() != HitResult.Type.MISS;
        if (blocked) to = wall.getLocation();
        Vec3 facing = motion.normalize().scale(RADIUS);
        level.sendParticles(ApexPhantoms.SONIC_RING.get(), from.x, from.y, from.z, 0, facing.x, facing.y, facing.z, 1);

        Entity owner = this.getOwner();
        for (Entity target : this.targets(from, to)) {
            this.passed.add(target);
            this.strike(new EntityHitResult(target));
            if (this.isRemoved()) return;
            if (this.sentBack(owner, motion)) {
                this.passed.clear();
                this.travelled = 0;
                return;
            }
        }
        this.setPos(to);
        this.travelled += motion.length();
        if (blocked) this.strike(wall);
        if (blocked || this.travelled >= RANGE) this.discard();
    }

    private void strike(HitResult hit) {
        if (!EventHooks.onProjectileImpact(this, hit)) this.hitTargetOrDeflectSelf(hit);
    }

    /** Whether someone has parried it since. */
    private boolean sentBack(@Nullable Entity owner, Vec3 motion) {
        return this.getOwner() != owner || !this.getDeltaMovement().equals(motion);
    }

    /** Everyone it reaches between two points, nearest first. */
    private List<Entity> targets(Vec3 from, Vec3 to) {
        return this.level().getEntities(this, new AABB(from, to).inflate(RADIUS), this::canHitEntity).stream().filter(target -> {
            AABB reach = target.getBoundingBox().inflate(RADIUS);
            return reach.contains(from) || reach.clip(from, to).isPresent();
        }).sorted(Comparator.comparingDouble(target -> target.distanceToSqr(from))).toList();
    }

    /** It is meant for players. Once a player has sent it back, it is meant for monsters as well. */
    @Override
    protected boolean canHitEntity(Entity target) {
        Entity owner = this.getOwner();
        if (target == owner || target.isSpectator() || this.passed.contains(target) || !super.canHitEntity(target)) return false;
        return target instanceof Player || owner instanceof Player && target instanceof Enemy;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (!(hit.getEntity() instanceof LivingEntity target)) return;
        Entity owner = this.getOwner();
        Vec3 motion = this.getDeltaMovement();
        DamageSource source = this.damageSources().source(PhathomContent.SHRIEK_DAMAGE, this, owner);
        boolean shielded = target.isDamageSourceBlocked(source), touched;
        float lastHurt = ((LivingEntityAccessor) target).apex$lastHurt();
        touching = target;
        try {
            touched = target.hurt(source, TOUCH);
        } finally {
            touching = null;
            ((LivingEntityAccessor) target).apex$setLastHurt(lastHurt);
        }
        if (touched) {
            if (target instanceof Player) target.addEffect(new MobEffectInstance(PhathomContent.WOOZY, this.random.nextIntBetweenInclusive(SHORTEST, LONGEST)), this.getEffectSource());
        } else if (shielded && !this.sentBack(owner, motion)) {
            this.discard();
        }
    }
}
