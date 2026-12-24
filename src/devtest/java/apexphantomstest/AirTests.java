package apexphantomstest;

import io.github.ashrielv.apexphantoms.Config;
import io.github.ashrielv.apexphantoms.ai.PhantomBrain.State;
import io.github.ashrielv.apexphantoms.flight.ElytraPhysics;
import io.github.ashrielv.apexphantoms.flight.PlayerFlight;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder("apex_phantoms_air")
@PrefixGameTestTemplate(false)
public final class AirTests {
    private static final double ROCKET_SPEED = 1.67;

    private AirTests() {
    }

    /** Someone rockets away in a straight line. The phantom aligns, boosts, keeps pace, gains slowly, strikes and folds their wings. */
    @GameTest(template = "pad", batch = "a1", timeoutTicks = 3000)
    public static void runsDownARocketFlyer(GameTestHelper helper) {
        Range range = new Range(helper, 900);
        ServerPlayer player = range.player(Vec3.ZERO);
        Phantom phantom = range.phantom(new Vec3(-25, 30, 20));
        int[] tick = {0}, cutAt = {-1};
        double[] speed = {0.6};
        range.run("rocket", 480, () -> {
            int now = tick[0]++;
            player.setHealth(20);
            if (now == 0) {
                player.setPos(range.origin.add(0, 40, 0));
                player.startFallFlying();
            }
            speed[0] = Math.min(ROCKET_SPEED, speed[0] + 0.1);
            range.glide(player, new Vec3(speed[0], 0, 0));
            Range.Sample sample = range.record(phantom, player);
            if (cutAt[0] < 0 && now > 5 && !player.isFallFlying()) {
                cutAt[0] = now;
                // Pressing jump again has to work right away.
                helper.assertTrue(player.tryToStartFallFlying(), "could not open the elytra again");
                Tests.LOG.info("ROCKET struck at tick {} at speed {}", now, sample.speed());
            }
        }, () -> {
            List<Range.Sample> log = range.samples;
            helper.assertTrue(log.stream().limit(6).anyMatch(s -> s.state() == State.ALIGN), "did not react to the take-off");
            helper.assertTrue(log.stream().limit(20).anyMatch(Range.Sample::shriek), "did not boost after them");
            helper.assertTrue(cutAt[0] > 0, "never cancelled the flight");
            List<Range.Sample> cruise = log.stream().filter(s -> s.state() == State.PURSUE && s.tick() > 40 && s.tick() < cutAt[0]).toList();
            Tests.LOG.info("ROCKET pursuit {} ticks, phantom speed {} to {}, gap {} to {}", cruise.size(), cruise.stream().mapToDouble(Range.Sample::speed).min().orElse(0),
                    cruise.stream().mapToDouble(Range.Sample::speed).max().orElse(0), cruise.isEmpty() ? 0 : cruise.getFirst().distance(), cruise.isEmpty() ? 0 : cruise.getLast().distance());
            for (Range.Sample s : cruise) helper.assertTrue(s.speed() > ROCKET_SPEED - 0.15 && s.speed() < ROCKET_SPEED + 0.8, "speed " + s.speed() + " at " + s.tick());
        });
    }

    /** Only real boosts count, whatever causes them, and the phantom answers each one. */
    @GameTest(template = "pad", batch = "a2", timeoutTicks = 3000)
    public static void answersAnyBoost(GameTestHelper helper) {
        Range range = new Range(helper, 700);
        ServerPlayer player = range.player(Vec3.ZERO);
        Phantom phantom = range.phantom(new Vec3(-70, 150, 0));
        int[] tick = {0};
        Vec3[] velocity = {new Vec3(0.8, 0, 0)};
        int[] seen = new int[4];
        range.run("boosts", 330, () -> {
            int now = tick[0]++;
            player.setHealth(20);
            if (now == 0) {
                player.setPos(range.origin.add(0, 190, 0));
                player.startFallFlying();
            }
            if (now == 20) seen[0] = PlayerFlight.of(player).impulses();
            // A proper glide that dives and climbs, straight from the vanilla formula.
            double pitch = Math.toRadians(now < 180 ? 25 * Math.sin(now / 18.0) : 5);
            Vec3 look = new Vec3(Math.cos(pitch), -Math.sin(pitch), 0);
            if (now == 180) seen[1] = PlayerFlight.of(player).impulses();
            if (now >= 180 && now < 188) velocity[0] = velocity[0].add(look.scale(0.18)); // some modded thruster
            if (now == 250) {
                seen[2] = PlayerFlight.of(player).impulses();
                player.stopFallFlying();
            }
            if (now < 250) velocity[0] = ElytraPhysics.playerStep(velocity[0], look, ElytraPhysics.GRAVITY);
            else velocity[0] = velocity[0].add(0, -ElytraPhysics.GRAVITY, 0).multiply(0.91, 0.98, 0.91);
            player.setOnGround(false);
            player.setPos(player.position().add(velocity[0]));
            player.setKnownMovement(velocity[0]);
            player.setYRot(-90);
            player.setXRot((float) Math.toDegrees(pitch));
            range.record(phantom, player);
        }, () -> {
            seen[3] = PlayerFlight.of(player).impulses();
            Tests.LOG.info("BOOSTS after take-off {}, after gliding {}, after the thruster {}, after falling {}", seen[0], seen[1], seen[2], seen[3]);
            helper.assertTrue(seen[1] == seen[0], "mistook gliding for a boost");
            helper.assertTrue(seen[2] > seen[1], "missed the thruster");
            helper.assertTrue(seen[3] > seen[2], "missed the free fall");
            helper.assertTrue(range.samples.stream().anyMatch(s -> s.tick() > 180 && s.tick() < 200 && s.shriek()), "did not boost after the thruster");
            helper.assertTrue(range.samples.stream().anyMatch(s -> s.tick() > 250 && s.tick() < 290 && s.shriek()), "did not boost after the fall");
            Range.Sample last = range.samples.getLast();
            helper.assertTrue(last.velocity().y < -0.8, "did not follow the fall: " + last.velocity());
        });
    }

    /** People on the ground are safe at a distance where people in the air are not. */
    @GameTest(template = "pad", batch = "a3", timeoutTicks = 2000)
    public static void seesFlyersFromFurtherAway(GameTestHelper helper) {
        Range range = new Range(helper, 300);
        ServerPlayer player = range.player(new Vec3(100, 0, 0));
        Phantom phantom = range.phantom(new Vec3(0, 26, 0));
        double[] near = {Double.MAX_VALUE};
        int[] tick = {0};
        range.run("sight", 160, () -> {
            int now = tick[0]++;
            Range.Sample sample = range.record(phantom, player);
            if (now < 60) {
                range.stand(player, new Vec3(phantom.getX() - range.origin.x + 80, 0, 0));
                helper.assertTrue(sample.state() == State.SCAN, "saw someone on the ground from " + sample.distance());
            } else {
                if (now == 60) {
                    player.setPos(player.position().add(0, 12, 0));
                    player.startFallFlying();
                }
                range.glide(player, new Vec3(0.9, 0.02, 0));
                near[0] = Math.min(near[0], sample.distance());
            }
        }, () -> {
            helper.assertTrue(range.samples.stream().anyMatch(s -> s.tick() >= 60 && s.tick() < 66 && (s.state() == State.ALIGN || s.state() == State.PURSUE)), "did not notice the take-off");
            Tests.LOG.info("SIGHT ground {} air {}", Config.groundSight(), Config.airSight());
        });
    }

    /** A phantom busy with one player ignores another taking off. */
    @GameTest(template = "pad", batch = "a4", timeoutTicks = 2000)
    public static void staysLockedOn(GameTestHelper helper) {
        Range range = new Range(helper, 300);
        ServerPlayer first = range.player(Vec3.ZERO), second = range.player(new Vec3(100, 0, 0));
        Phantom phantom = range.phantom(new Vec3(4, 26, 0));
        int[] tick = {0};
        range.run("locked", 260, () -> {
            int now = tick[0]++;
            first.setHealth(20);
            range.record(phantom, first);
            if (now < 80) return;
            if (now == 80) {
                helper.assertTrue(Range.brain(phantom).prey() == first, "not locked on yet");
                second.setPos(range.origin.add(-60, 20, 25));
                second.startFallFlying();
            }
            range.glide(second, new Vec3(0.9, 0, 0));
            helper.assertTrue(Range.brain(phantom).prey() == first, "switched to the other player");
        }, () -> {
        });
    }

    /** Turning does not shake it off. */
    @GameTest(template = "pad", batch = "a5", timeoutTicks = 2000)
    public static void followsTurns(GameTestHelper helper) {
        Range range = new Range(helper, 200);
        ServerPlayer player = range.player(Vec3.ZERO);
        Phantom phantom = range.phantom(new Vec3(40, 40, -30));
        int[] tick = {0}, cuts = {0};
        range.run("turns", 700, () -> {
            int now = tick[0]++;
            player.setHealth(20);
            if (now == 0) {
                player.setPos(range.origin.add(100, 45, -65));
                player.startFallFlying();
            }
            double angle = now * 0.02 + Math.sin(now / 20.0) * 0.4;
            range.glide(player, new Vec3(Math.cos(angle) * 1.3, Math.sin(now / 25.0) * 0.25, Math.sin(angle) * 1.3));
            range.record(phantom, player);
            if (now > 1 && !player.isFallFlying()) {
                cuts[0]++;
                player.startFallFlying();
            }
        }, () -> {
            Tests.LOG.info("TURNS strikes that landed {} of {}, furthest {}", cuts[0], Tests.entries(range.samples, State.STRIKE),
                    range.samples.stream().skip(60).mapToDouble(Range.Sample::distance).max().orElse(0));
            helper.assertTrue(cuts[0] >= 1, "never landed a strike");
            helper.assertTrue(range.samples.stream().skip(60).allMatch(s -> s.distance() < 80), "fell behind");
        });
    }
}
