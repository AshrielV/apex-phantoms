package io.github.ashrielv.apexphantoms.flight;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Watches how every player moves through the air.
 * A boost is any gain in speed that gliding from the last tick's velocity cannot explain, so its source does not matter:
 * rockets, riptide, modded thrusters and folding the wings to drop all count.
 */
public final class PlayerFlight {
    private static final Map<Player, PlayerFlight> FLIGHTS = new WeakHashMap<>();
    private static final double IMPULSE = 0.25;
    private static final int GROUNDED_TICKS = 3;

    private Vec3 velocity = Vec3.ZERO;
    private Vec3 smoothed = Vec3.ZERO;
    private boolean gliding;
    private boolean airborne;
    private int grounded;
    private double unexplained;
    private int impulses;
    private int quiet;

    private PlayerFlight() {
    }

    public static PlayerFlight of(Player player) {
        return FLIGHTS.computeIfAbsent(player, key -> new PlayerFlight());
    }

    public static void onLevelTick(LevelTickEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel level) {
            for (ServerPlayer player : level.players()) of(player).update(player);
        }
    }

    private void update(ServerPlayer player) {
        Vec3 previous = this.velocity;
        // The client reports one position per tick of its own, so this stays smooth when packets arrive in bursts.
        this.velocity = player.getKnownMovement();
        this.smoothed = this.smoothed.lerp(this.velocity, 0.5);

        this.gliding = player.isFallFlying() || player.getAbilities().flying && !player.isCreative() && !player.isSpectator();
        if (this.gliding) this.grounded = 0;
        else if (player.onGround() || player.isInWater() || player.isInLava() || player.isPassenger() || player.onClimbable()) this.grounded++;
        // Someone who took off stays a flying target until they land, wings open or not.
        this.airborne = this.gliding || this.airborne && this.grounded < GROUNDED_TICKS;

        if (this.quiet > 0) this.quiet--;
        if (!this.airborne) {
            this.unexplained = 0;
            return;
        }
        double gravity = player.getGravity();
        if (previous.y <= 0 && player.hasEffect(MobEffects.SLOW_FALLING)) gravity = Math.min(gravity, 0.01);
        double gain = this.velocity.length() - ElytraPhysics.playerStep(previous, player.getLookAngle(), gravity).length();
        this.unexplained = Math.max(0, this.unexplained * 0.85 + gain);
        if (this.unexplained > IMPULSE && this.quiet == 0) {
            this.impulses++;
            this.unexplained = 0;
            this.quiet = 10;
        }
    }

    /** Blocks per tick, averaged over the last few ticks. */
    public Vec3 velocity() {
        return this.smoothed;
    }

    public boolean gliding() {
        return this.gliding;
    }

    /** Gliding, or falling after a glide. */
    public boolean airborne() {
        return this.airborne;
    }

    /** Goes up by one with every boost. */
    public int impulses() {
        return this.impulses;
    }
}
