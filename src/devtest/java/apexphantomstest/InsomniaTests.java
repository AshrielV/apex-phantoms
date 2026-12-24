package apexphantomstest;

import io.github.ashrielv.apexphantoms.phathom.InsomniaSpawner;
import io.github.ashrielv.apexphantoms.phathom.Phathom;
import io.github.ashrielv.apexphantoms.phathom.PhathomSpawner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Consumer;

/** Who comes for the sleepless, when, and in which dimensions. The other world is an overworld that the test data adds. */
@GameTestHolder("apex_phantoms_rules")
@PrefixGameTestTemplate(false)
public final class InsomniaTests {
    private static final ResourceKey<Level> OTHERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("apex_phantoms_devtest:otherworld"));
    private static final int NIGHT = 18000, DAY = 6000;

    private InsomniaTests() {
    }

    private record Came(int phantoms, int phathoms) {
    }

    /** Runs everything a dimension spawns by itself for 50 minutes, and counts instead of letting it in. */
    private static Came wait(ServerLevel level) {
        int[] came = new int[2];
        Consumer<EntityJoinLevelEvent> count = event -> {
            if (event.getLevel() != level) return;
            if (event.getEntity() instanceof Phantom) came[0]++;
            if (event.getEntity() instanceof Phathom) came[1]++;
            event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, count);
        try {
            for (int i = 0; i < 60000; i++) level.tickCustomSpawners(true, false);
        } finally {
            NeoForge.EVENT_BUS.unregister(count);
        }
        return new Came(came[0], came[1]);
    }

    private static void time(MinecraftServer server, long time) {
        server.overworld().setDayTime(time);
        server.getAllLevels().forEach(Level::updateSkyBrightness);
    }

    /** Ticks fly by here, and the light engine works on its own thread. This lets it finish with a new cave. */
    private static void darken(GameTestHelper helper, ServerLevel level, Vec3 cave) {
        BlockPos middle = BlockPos.containing(cave);
        darken(helper, level, middle.offset(-14, 1, -14), middle.offset(14, 3, 14));
    }

    private static void darken(GameTestHelper helper, ServerLevel level, BlockPos from, BlockPos to) {
        for (int i = 0; i < 400; i++) {
            boolean dark = true;
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) dark &= level.getBrightness(LightLayer.SKY, pos) == 0 && level.getBrightness(LightLayer.BLOCK, pos) == 0;
            if (dark) return;
            level.getChunkSource().getLightEngine().tryScheduleUpdate();
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        helper.fail("there is still light in the cave in " + level.dimension().location());
    }

    static Object field(Class<?> type, String name, Object owner) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Changes the config for a while, without writing it to the file. */
    static void config(String name, Object value) {
        try {
            ModConfigSpec spec = (ModConfigSpec) field(Class.forName("io.github.ashrielv.apexphantoms.Config"), "SPEC", null);
            ModConfigSpec.ConfigValue<Object> option = spec.getValues().get(name);
            option.set(value == null ? option.getDefault() : value);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An earlier run may have left a file with other values. */
    static void defaults() {
        for (String name : new String[]{"insomniaDimensions", "phathoms", "phathomsOnlyAtNight", "phathomDepth", "mostPhathoms"}) config(name, null);
    }

    private static void dimensions(String... names) {
        config("insomniaDimensions", List.of(names));
    }

    private static void expect(GameTestHelper helper, String where, Came came, boolean phantoms, boolean phathoms) {
        Tests.LOG.info("PHATHOM insomnia, {}: {}", where, came);
        helper.assertTrue(came.phantoms > 0 == phantoms && came.phathoms > 0 == phathoms, where + ": " + came);
    }

    @GameTest(template = "pad", batch = "p9", timeoutTicks = 600)
    public static void comesWhereAndWhenPhantomsDo(GameTestHelper helper) {
        defaults();
        Range range = new Range(helper, 0);
        MinecraftServer server = range.level.getServer();
        ServerLevel other = server.getLevel(OTHERWORLD);
        helper.assertTrue(other != null, "the test data did not add the other world");
        server.setDifficulty(Difficulty.NORMAL, true);
        long before = server.overworld().getDayTime();
        range.own(Cave.carve(range.level, BlockPos.containing(range.origin)));
        ServerPlayer player = range.player(Vec3.ZERO);
        // Vanilla's phantoms only come to those at height 63 or above, and this world's grass is far below that.
        // The test world is kept, so everything happens at the test's own random place, in every dimension.
        Vec3 surface = new Vec3(range.origin.x - 45, 70, range.origin.z);
        BlockPos middle = BlockPos.containing(range.origin);
        other.getChunk(middle);
        Vec3 cave = new Vec3(range.origin.x, other.getHeight(Heightmap.Types.MOTION_BLOCKING, middle.getX(), middle.getZ()), range.origin.z);
        int[] tick = {0};
        range.run("insomnia", 160, () -> {
            // Without a player nearby the chunks would unload before the light has settled.
            if (++tick[0] == 110) Cave.carve(other, BlockPos.containing(cave));
            if (tick[0] == 60) {
                darken(helper, range.level, range.origin);
                player.getStats().setValue(player, Stats.CUSTOM.get(Stats.TIME_SINCE_REST), 720000);
                try {
                    time(server, NIGHT);
                    expect(helper, "overworld cave at night", wait(range.level), false, true);
                    range.level.getGameRules().getRule(GameRules.RULE_DOINSOMNIA).set(false, server);
                    expect(helper, "overworld cave without doInsomnia", wait(range.level), false, false);
                    range.level.getGameRules().getRule(GameRules.RULE_DOINSOMNIA).set(true, server);
                    time(server, DAY);
                    expect(helper, "overworld cave by day", wait(range.level), false, false);
                    config("phathomsOnlyAtNight", false);
                    expect(helper, "overworld cave by day, any time allowed", wait(range.level), false, true);
                    config("phathomsOnlyAtNight", null);
                    player.moveTo(surface);
                    expect(helper, "overworld surface by day", wait(range.level), false, false);
                    time(server, NIGHT);
                    expect(helper, "overworld surface at night", wait(range.level), true, false);
                } finally {
                    range.level.getGameRules().getRule(GameRules.RULE_DOINSOMNIA).set(true, server);
                    config("phathomsOnlyAtNight", null);
                    time(server, before);
                }
                player.teleportTo(other, cave.x, cave.y, cave.z, 0, 0);
            }
        }, () -> {
            helper.assertTrue(player.serverLevel() == other && other.players().contains(player), "the player is not in the other world");
            darken(helper, other, cave);
            helper.assertTrue(PhathomSpawner.underground(other, player.blockPosition()), "the other cave does not count as underground");
            try {
                time(server, NIGHT);
                expect(helper, "other cave, not in the config", wait(other), false, false);
                dimensions("apex_phantoms_devtest:otherworld");
                expect(helper, "other cave at night", wait(other), false, true);
                player.moveTo(surface);
                expect(helper, "other surface at night", wait(other), true, false);
                time(server, DAY);
                expect(helper, "other surface by day", wait(other), false, false);
                time(server, NIGHT);
                dimensions("apex_phantoms_devtest:*");
                expect(helper, "other surface, all of the mod's", wait(other), true, false);
                dimensions("*");
                expect(helper, "other surface, all there are", wait(other), true, false);
                dimensions("minecraft:*", "another_mod:otherworld");
                expect(helper, "other surface, only others in the config", wait(other), false, false);

                // The nether has a roof but no sky, which vanilla's phantoms would not mind.
                ServerLevel nether = server.getLevel(Level.NETHER);
                BlockPos end = BlockPos.containing(cave.x, 40, cave.z);
                for (BlockPos pos : BlockPos.betweenClosed(end.offset(-3, -2, -4), end.offset(43, 5, 4))) {
                    int x = pos.getX() - end.getX(), y = pos.getY() - end.getY(), z = pos.getZ() - end.getZ();
                    boolean open = x >= 0 && x <= 40 && y >= 0 && y < 3 && Math.abs(z) < 2;
                    nether.setBlock(pos, (open ? Blocks.AIR : Blocks.NETHERRACK).defaultBlockState(), 2);
                }
                // Lava that was here before leaves its light behind for a moment.
                darken(helper, nether, end.offset(0, 0, -1), end.offset(40, 2, 1));
                player.teleportTo(nether, cave.x, 40, cave.z, 0, 0);
                dimensions();
                expect(helper, "nether, not in the config", wait(nether), false, false);
                dimensions("minecraft:the_nether");
                time(server, DAY);
                expect(helper, "nether", wait(nether), false, true);
            } finally {
                config("insomniaDimensions", null);
                time(server, before);
            }
            for (ServerLevel level : server.getAllLevels()) {
                List<?> spawners = (List<?>) field(ServerLevel.class, "customSpawners", level);
                List<InsomniaSpawner> ours = spawners.stream().filter(InsomniaSpawner.class::isInstance).map(InsomniaSpawner.class::cast).toList();
                boolean vanilla = spawners.stream().anyMatch(PhantomSpawner.class::isInstance);
                helper.assertTrue(ours.size() == 1, ours.size() + " spawners in " + level.dimension().location());
                helper.assertTrue(vanilla == (level.dimension() == Level.OVERWORLD), "vanilla's phantoms in " + level.dimension().location());
                helper.assertTrue(vanilla == (field(InsomniaSpawner.class, "phantoms", ours.get(0)) == null), "phantoms twice in " + level.dimension().location());
            }
        });
    }
}
