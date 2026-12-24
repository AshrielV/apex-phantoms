package apexphantomstest;

import io.github.ashrielv.apexphantoms.ai.PhantomBrain.State;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@GameTestHolder("apex_phantoms_ground")
@PrefixGameTestTemplate(false)
public final class GroundTests {
    private GroundTests() {
    }

    /** One boosted surprise attack, then unboosted dives of both kinds, each followed by a shriek and a climb. */
    @GameTest(template = "pad", batch = "g1", timeoutTicks = 4000)
    public static void surpriseThenDives(GameTestHelper helper) {
        Range range = new Range(helper, 0);
        ServerPlayer player = range.player(Vec3.ZERO);
        Phantom phantom = range.phantom(new Vec3(6, 27, -4));
        Noise noise = new Noise(range.level);
        range.run("surprise_then_dives", 3500, () -> {
            player.setHealth(20);
            range.record(phantom, player);
        }, () -> {
            List<Range.Sample> log = range.samples;
            helper.assertTrue(log.stream().anyMatch(s -> s.state() == State.DIVE_BOMB), "never dive bombed");
            Set<String> shapes = new HashSet<>();
            int bombs = 0, dives = 0, hits = 0, climbs = 0;
            for (int i = 1; i < log.size(); i++) {
                Range.Sample now = log.get(i), before = log.get(i - 1);
                if (now.state() == State.DIVE_BOMB && before.state() != State.DIVE_BOMB) {
                    helper.assertTrue(dives == 0, "dive bombed after a dive");
                    bombs++;
                }
                if (now.state() == State.DIVE) helper.assertTrue(!now.shriek(), "shrieked during a dive at " + i);
                if (now.state() == State.DIVE && before.state() != State.DIVE) {
                    dives++;
                    shapes.add(now.shape());
                }
                if (now.state() == State.BREAK_AWAY && before.state() == State.DIVE && i + 25 < log.size()) {
                    helper.assertTrue(log.subList(i, i + 12).stream().anyMatch(Range.Sample::shriek), "no shriek after the dive at " + i);
                }
                if (now.state() == State.CIRCLE && before.state() == State.BREAK_AWAY) climbs++;
                if (now.state() == State.BREAK_AWAY && before.state() != State.BREAK_AWAY && log.subList(Math.max(0, i - 3), i + 1).stream().anyMatch(s -> s.distance() < 3)) hits++;
            }
            var heard = noise.stop();
            int boosts = (int) log.stream().filter(Range.Sample::shriek).count();
            Tests.LOG.info("GROUND heard {} in {} ticks, boosts {}", heard, log.size(), boosts);
            helper.assertTrue(heard.keySet().stream().allMatch(Set.of("apex_phantoms:entity.phantom.shriek", "minecraft:entity.phantom.bite")::contains), "other noises: " + heard);
            helper.assertTrue(heard.get("apex_phantoms:entity.phantom.shriek") == boosts, "shrieks without a boost");
            Tests.LOG.info("GROUND bombs {} dives {} hits {} climbs {} shapes {}", bombs, dives, hits, climbs, shapes);
            helper.assertTrue(bombs == 1, bombs + " dive bombs");
            helper.assertTrue(dives >= 6, "only " + dives + " dives");
            helper.assertTrue(shapes.containsAll(Set.of("LOW_PASS", "PLUNGE")), "shapes " + shapes);
            helper.assertTrue(hits >= (dives + bombs) * 0.7, hits + " hits in " + (dives + bombs) + " attacks on a player standing still");
        });
    }

    /** Under a roof the phantom keeps scanning overhead. Once the roof is gone it attacks. */
    @GameTest(template = "pad", batch = "g2", timeoutTicks = 2000)
    public static void scansUntilItSeesThePlayer(GameTestHelper helper) {
        Range range = new Range(helper, 0);
        ServerPlayer player = range.player(Vec3.ZERO);
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) range.block(x, 3, z, Blocks.STONE.defaultBlockState());
        for (int x = -12; x <= 12; x++) for (int y = 0; y < 3; y++) for (int side : new int[]{-12, 12}) {
            range.block(x, y, side, Blocks.STONE.defaultBlockState());
            range.block(side, y, x, Blocks.STONE.defaultBlockState());
        }
        Phantom phantom = range.phantom(new Vec3(8, 26, 3));
        int[] tick = {0};
        range.run("scan", 1000, () -> {
            player.setHealth(20);
            Range.Sample sample = range.record(phantom, player);
            if (tick[0]++ < 500) {
                helper.assertTrue(sample.state() == State.SCAN, "left the scan under a roof: " + sample.state());
                helper.assertTrue(!sample.shriek(), "shrieked while scanning");
                helper.assertTrue(tick[0] < 60 || sample.phantom().subtract(sample.player()).horizontalDistance() < 30, "strayed from the player");
            } else if (tick[0] == 501) {
                for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) range.block(x, 3, z, Blocks.AIR.defaultBlockState());
            }
        }, () -> helper.assertTrue(range.samples.stream().anyMatch(s -> s.state() == State.DIVE_BOMB && s.tick() < 700), "did not attack in the open"));
    }

    /** The player stands in a niche open to one side. The phantom has to find that side. */
    @GameTest(template = "pad", batch = "g3", timeoutTicks = 3000)
    public static void findsTheOpenAngle(GameTestHelper helper) {
        Range range = new Range(helper, 0);
        ServerPlayer player = range.player(Vec3.ZERO);
        for (int x = -4; x <= 3; x++) for (int z = -4; z <= 4; z++) range.block(x, 9, z, Blocks.STONE.defaultBlockState());
        for (int y = 0; y < 9; y++) for (int i = -4; i <= 4; i++) {
            range.block(-5, y, i, Blocks.STONE.defaultBlockState());
            if (i < 4) range.block(i, y, -5, Blocks.STONE.defaultBlockState());
            if (i < 4) range.block(i, y, 5, Blocks.STONE.defaultBlockState());
        }
        Phantom phantom = range.phantom(new Vec3(-3, 27, 2));
        range.run("niche", 2000, () -> {
            player.setHealth(20);
            range.record(phantom, player);
        }, () -> {
            Tests.LOG.info("NICHE first bomb at {}, closest {}", range.samples.stream().filter(s -> s.state() == State.DIVE_BOMB).findFirst().map(Range.Sample::tick).orElse(-1),
                    range.samples.stream().mapToDouble(Range.Sample::distance).min().orElse(-1));
            long attacks = Tests.entries(range.samples, State.DIVE), hits = Tests.hits(range.samples);
            Tests.LOG.info("NICHE dives {} hits {}", attacks, hits);
            helper.assertTrue(hits >= 3, "only got to the player " + hits + " times");
        });
    }

    /** Someone running in a circle still gets hit now and then, and the phantom never leaves them alone. */
    @GameTest(template = "pad", batch = "g4", timeoutTicks = 3000)
    public static void huntsARunner(GameTestHelper helper) {
        Range range = new Range(helper, 0);
        ServerPlayer player = range.player(Vec3.ZERO);
        Phantom phantom = range.phantom(new Vec3(6, 27, -4));
        int[] tick = {0};
        range.run("runner", 2400, () -> {
            player.setHealth(20);
            double angle = tick[0]++ * 0.28 / 20;
            Vec3 next = range.origin.add(Math.cos(angle) * 20 - 20, 0, Math.sin(angle) * 20);
            player.setKnownMovement(next.subtract(player.position()));
            player.setPos(next);
            player.setOnGround(true);
            range.record(phantom, player);
        }, () -> {
            long attacks = Tests.entries(range.samples, State.DIVE) + Tests.entries(range.samples, State.DIVE_BOMB);
            long hits = Tests.hits(range.samples);
            Tests.LOG.info("RUNNER attacks {} hits {}", attacks, hits);
            helper.assertTrue(attacks >= 4, "only " + attacks + " attacks");
            helper.assertTrue(hits >= 1, "never hit a runner");
        });
    }
}
