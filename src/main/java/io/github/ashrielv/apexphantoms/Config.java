package io.github.ashrielv.apexphantoms;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Read by the server only. Speeds are in blocks per second here and in blocks per tick everywhere else. */
public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.DoubleValue CIRCLE_HEIGHT = BUILDER
            .comment("How many blocks above a player phantoms circle.")
            .defineInRange("circleHeight", 24.0, 10.0, 64.0);
    private static final ModConfigSpec.DoubleValue GROUND_SIGHT_MARGIN = BUILDER
            .comment("How much further than circleHeight phantoms can spot a player on the ground.")
            .defineInRange("groundSightMargin", 8.0, 0.0, 64.0);
    private static final ModConfigSpec.DoubleValue AIR_SIGHT_RANGE = BUILDER
            .comment("How far phantoms can spot a flying player. Phantoms despawn beyond 128 blocks.")
            .defineInRange("airSightRange", 128.0, 16.0, 128.0);
    private static final ModConfigSpec.DoubleValue SECONDS_BETWEEN_ATTACKS = BUILDER
            .comment("How long phantoms circle between dives, on average.")
            .defineInRange("secondsBetweenAttacks", 4.0, 0.0, 120.0);
    private static final ModConfigSpec.DoubleValue GROUND_BOOST_SPEED = BUILDER
            .comment("Blocks per second a shriek reaches around players on the ground.")
            .defineInRange("groundBoostSpeed", 30.0, 16.0, 200.0);
    private static final ModConfigSpec.DoubleValue MAX_GLIDE_SPEED = BUILDER
            .comment("The fastest a phantom can ever fly, in blocks per second. An elytra with rockets reaches about 33.")
            .defineInRange("maxGlideSpeed", 80.0, 20.0, 200.0);
    private static final ModConfigSpec.DoubleValue CLOSING_SPEED = BUILDER
            .comment("How much faster than a flying player phantoms try to fly, in blocks per second.")
            .defineInRange("closingSpeed", 3.0, 0.5, 40.0);
    private static final ModConfigSpec.DoubleValue STRIKE_DISTANCE = BUILDER
            .comment("How close a phantom gets to a flying player before it boosts to strike.")
            .defineInRange("strikeDistance", 10.0, 3.0, 32.0);

    static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }

    public static double circleHeight() {
        return CIRCLE_HEIGHT.get();
    }

    public static double groundSight() {
        return CIRCLE_HEIGHT.get() + GROUND_SIGHT_MARGIN.get();
    }

    public static double airSight() {
        return AIR_SIGHT_RANGE.get();
    }

    public static int ticksBetweenAttacks() {
        return (int) (SECONDS_BETWEEN_ATTACKS.get() * 20);
    }

    public static double groundBoostSpeed() {
        return GROUND_BOOST_SPEED.get() / 20;
    }

    public static double maxGlideSpeed() {
        return MAX_GLIDE_SPEED.get() / 20;
    }

    public static double closingSpeed() {
        return CLOSING_SPEED.get() / 20;
    }

    public static double strikeDistance() {
        return STRIKE_DISTANCE.get();
    }
}
