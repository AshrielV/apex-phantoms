package apexphantomstest;

import io.github.ashrielv.apexphantoms.phathom.Phathom;
import io.github.ashrielv.apexphantoms.phathom.Phathom.Action;
import io.github.ashrielv.apexphantoms.phathom.PhathomBrain.Mood;
import io.github.ashrielv.apexphantoms.phathom.PhathomContent;
import io.github.ashrielv.apexphantoms.phathom.PhathomSpawner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;

@GameTestHolder("apex_phantoms_phathom")
@PrefixGameTestTemplate(false)
public final class PhathomTests {
    private record Sample(Mood mood, Action action, int actionTick, Direction surface, Vec3 at, Vec3 player, float lost, int woozy) {
        double distance() {
            return this.at.distanceTo(this.player);
        }
    }

    /** One phathom, one player and a cave. */
    private static final class Hunt {
        final GameTestHelper helper;
        final Range range;
        final ServerPlayer player;
        final Phathom phathom;
        final List<Sample> log = new ArrayList<>();

        Hunt(GameTestHelper helper, Vec3 at) {
            this.helper = helper;
            this.range = new Range(helper, 0);
            this.range.own(Cave.carve(this.range.level, BlockPos.containing(this.range.origin)));
            this.player = this.range.player(Vec3.ZERO);
            this.phathom = this.range.phathom(at);
        }

        void walk(Vec3 offset) {
            Vec3 to = this.range.origin.add(offset), move = to.subtract(this.player.position());
            this.player.setPos(to);
            this.player.setOnGround(true);
            this.player.setKnownMovement(move);
        }

        void face(Vec3 point) {
            this.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, point);
        }

        void run(String name, int ticks, IntConsumer tick, Runnable check) {
            this.range.run(name, ticks, () -> {
                MobEffectInstance woozy = this.player.getEffect(PhathomContent.WOOZY);
                int left = woozy == null ? 0 : woozy.getDuration();
                // Effects do not wear off on these players, and a shorter one would go unnoticed.
                this.player.removeEffect(PhathomContent.WOOZY);
                this.log.add(new Sample(this.phathom.brain().mood(), this.phathom.action(), this.phathom.actionTicks(), this.phathom.surface(), this.phathom.position(),
                        this.player.position(), 20 - this.player.getHealth(), left));
                this.player.setHealth(20);
                this.player.getFoodData().setFoodLevel(20);
                tick.accept(this.log.size());
            }, () -> {
                this.save(name);
                check.run();
            });
        }

        void save(String name) {
            StringBuilder csv = new StringBuilder("tick,mood,action,at,surface,x,y,z,px,py,pz,distance,lost,woozy\n");
            for (int i = 0; i < this.log.size(); i++) {
                Sample s = this.log.get(i);
                Vec3 at = s.at.subtract(this.range.origin), p = s.player.subtract(this.range.origin);
                csv.append(String.format(Locale.ROOT, "%d,%s,%s,%d,%s,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.1f,%d%n", i, s.mood, s.action, s.actionTick, s.surface,
                        at.x, at.y, at.z, p.x, p.y, p.z, s.distance(), s.lost, s.woozy));
            }
            try {
                Files.createDirectories(Path.of("flights"));
                Files.writeString(Path.of("flights", "phathom_" + name + ".csv"), csv);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        Map<Action, Integer> actions() {
            Map<Action, Integer> counts = new EnumMap<>(Action.class);
            for (int i = 1; i < this.log.size(); i++) {
                Sample now = this.log.get(i), last = this.log.get(i - 1);
                if (now.action != last.action || now.action != Action.NONE && now.actionTick < last.actionTick) counts.merge(now.action, 1, Integer::sum);
            }
            return counts;
        }

        /** The furthest it ever moved between taking aim and shrieking. */
        double slid() {
            double furthest = 0;
            for (int i = 4; i < this.log.size(); i++) {
                Sample now = this.log.get(i), aimed = this.log.get(i - 4);
                if (now.action == Action.SHRIEK && now.actionTick == 16 && aimed.action == Action.SHRIEK) furthest = Math.max(furthest, now.at.distanceTo(aimed.at));
            }
            return furthest;
        }

        /** How far each leap went. */
        List<Double> leaps() {
            List<Double> lengths = new ArrayList<>();
            Vec3 from = null;
            for (int i = 1; i < this.log.size(); i++) {
                boolean now = this.log.get(i).action.flying(), last = this.log.get(i - 1).action.flying();
                if (now && !last) from = this.log.get(i - 1).at;
                if (!now && last && from != null) lengths.add(from.distanceTo(this.log.get(i).at));
            }
            return lengths;
        }

        int landings(boolean ceiling) {
            int count = 0;
            for (int i = 1; i < this.log.size(); i++) {
                Direction now = this.log.get(i).surface, last = this.log.get(i - 1).surface;
                if (last == Direction.DOWN && (ceiling ? now == Direction.UP : now.getAxis().isHorizontal())) count++;
            }
            return count;
        }
    }

    private PhathomTests() {
    }

    private static void pause() {
        try {
            Thread.sleep(2);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** It stalks from above, then fights: long leaps, walls, ceilings, bites and shrieks, all of it against someone who wanders about. */
    @GameTest(template = "pad", batch = "p1", timeoutTicks = 4000)
    public static void huntsInTheCave(GameTestHelper helper) {
        Hunt hunt = new Hunt(helper, new Vec3(13, 1, 8));
        Noise noise = new Noise(hunt.range.level);
        hunt.run("hunt", 3600, tick -> {
            double angle = tick / 60.0;
            hunt.walk(new Vec3(Math.sin(angle) * 4, 0, Math.sin(angle * 2) * 2));
            hunt.player.setYRot(tick * 2);
            hunt.player.setXRot(0);
        }, () -> {
            var actions = hunt.actions();
            List<Double> leaps = hunt.leaps();
            double longest = leaps.stream().mapToDouble(d -> d).max().orElse(0), mean = leaps.stream().mapToDouble(d -> d).average().orElse(0);
            long bites = hunt.log.stream().filter(s -> s.lost > 0).count(), woozy = hunt.log.stream().filter(s -> s.woozy > 0).count();
            double furthestBite = hunt.log.stream().filter(s -> s.lost > 0).mapToDouble(Sample::distance).max().orElse(0);
            int stalked = (int) hunt.log.stream().takeWhile(s -> s.mood != Mood.FIGHT).count();
            double hanging = hunt.log.stream().filter(s -> s.surface != Direction.DOWN).count() / (double) hunt.log.size();
            Tests.LOG.info(String.format(Locale.ROOT, "PHATHOM hunt: stalked %d ticks, %s, leaps mean %.1f longest %.1f, walls %d ceilings %d (hanging %.0f%%), bites %d from up to %.1f, woozy %d times for %s ticks, server %.2f ms per tick", stalked, actions,
                    mean, longest, hunt.landings(false), hunt.landings(true), hanging * 100, bites, furthestBite, woozy, hunt.log.stream().filter(s -> s.woozy > 0).map(Sample::woozy).toList(),
                    hunt.range.level.getServer().getAverageTickTimeNanos() / 1.0E6));
            int still = 0, longestStill = 0;
            for (int i = 1; i < hunt.log.size(); i++) {
                boolean idle = hunt.log.get(i).mood == Mood.FIGHT && hunt.log.get(i).action == Action.NONE && hunt.log.get(i).at.distanceTo(hunt.log.get(i - 1).at) < 0.02;
                still = idle ? still + 1 : 0;
                longestStill = Math.max(longestStill, still);
            }
            Map<String, Integer> heard = noise.stop();
            Tests.LOG.info("PHATHOM hunt: heard {}", heard);
            int shrieks = heard.getOrDefault("apex_phantoms:entity.phathom.shriek", 0), snaps = heard.getOrDefault("minecraft:entity.phantom.bite", 0);
            helper.assertTrue(heard.values().stream().mapToInt(n -> n).sum() == shrieks + snaps, "other noises: " + heard);
            helper.assertTrue(shrieks > 0 && shrieks <= actions.getOrDefault(Action.SHRIEK, 0) && snaps == bites, shrieks + " shrieks and " + snaps + " snaps");
            double slid = hunt.slid();
            Tests.LOG.info(String.format(Locale.ROOT, "PHATHOM hunt: moved at most %.2f blocks between aiming and shrieking", slid));
            helper.assertTrue(slid < 0.1, "moved " + slid + " blocks between aiming and shrieking");
            Tests.LOG.info("PHATHOM hunt: idle for at most {} ticks while fighting", longestStill);
            helper.assertTrue(longestStill <= 110, "hung around for " + longestStill + " ticks in a fight");
            helper.assertTrue(leaps.size() >= 25, "only " + leaps.size() + " leaps");
            helper.assertTrue(longest >= 14, "longest leap " + longest);
            helper.assertTrue(hunt.landings(false) >= 8, "walls " + hunt.landings(false));
            helper.assertTrue(hunt.landings(true) >= 2, "ceilings " + hunt.landings(true));
            helper.assertTrue(bites >= 6, "bites " + bites);
            helper.assertTrue(furthestBite < 3.5, "hurt from " + furthestBite + " blocks away");
            helper.assertTrue(actions.getOrDefault(Action.SHRIEK, 0) >= 4, "shrieks " + actions);
            helper.assertTrue(woozy >= actions.get(Action.SHRIEK) * 0.5, "only " + woozy + " of " + actions.get(Action.SHRIEK) + " shrieks hit someone strolling about");
            helper.assertTrue(hunt.log.stream().allMatch(s -> s.woozy == 0 || s.woozy >= 80 && s.woozy <= 160), "woozy for the wrong time");
        });
    }

    /** Someone who keeps running at it cannot stay close: it flips away. */
    @GameTest(template = "pad", batch = "p2", timeoutTicks = 4000)
    public static void dodgesWhoeverComesClose(GameTestHelper helper) {
        Hunt hunt = new Hunt(helper, new Vec3(6, 0, 0));
        hunt.run("dodge", 3000, tick -> {
            Vec3 way = hunt.phathom.position().subtract(hunt.player.position()).multiply(1, 0, 1);
            Vec3 at = hunt.player.position().subtract(hunt.range.origin);
            if (way.length() > 1.5) at = at.add(way.normalize().scale(0.25));
            if (at.horizontalDistance() < 6.5) hunt.walk(new Vec3(at.x, 0, at.z));
            hunt.face(hunt.phathom.getEyePosition());
            if (tick % 40 == 0 && way.length() < 3 && hunt.phathom.getY() < hunt.player.getY() + 2) hunt.phathom.hurt(hunt.player.damageSources().playerAttack(hunt.player), 1);
            hunt.phathom.setHealth(20);
        }, () -> {
            int flips = hunt.actions().getOrDefault(Action.FLIP, 0);
            double nearest = Double.MAX_VALUE, gained = 0;
            for (int i = 1; i < hunt.log.size(); i++) {
                if (hunt.log.get(i).action != Action.FLIP || hunt.log.get(i - 1).action == Action.FLIP) continue;
                Sample end = hunt.log.get(Math.min(i + 20, hunt.log.size() - 1));
                nearest = Math.min(nearest, end.distance());
                gained += end.distance() - hunt.log.get(i).distance();
            }
            Tests.LOG.info(String.format(Locale.ROOT, "PHATHOM dodge: %d flips, each gaining %.1f blocks, nearest afterwards %.1f, %s", flips, gained / Math.max(1, flips), nearest, hunt.actions()));
            helper.assertTrue(flips >= 6, "only " + flips + " flips");
            helper.assertTrue(gained / flips > 3, "flips gain only " + gained / flips);
        });
    }

    /** Someone who runs sideways once it holds still to shriek is not hit. */
    @GameTest(template = "pad", batch = "p3", timeoutTicks = 9000)
    public static void shriekCanBeSidestepped(GameTestHelper helper) {
        Hunt hunt = new Hunt(helper, new Vec3(12, 0, 0));
        Vec3[] run = {Vec3.ZERO, null};
        hunt.run("sidestep", 8000, tick -> {
            boolean warned = hunt.phathom.action() == Action.SHRIEK && hunt.phathom.actionTicks() > 6;
            boolean recently = hunt.log.subList(Math.max(0, hunt.log.size() - 16), hunt.log.size()).stream().anyMatch(s -> s.action == Action.SHRIEK);
            if (warned && run[1] == null) {
                // At right angles to the line of fire, on whichever side there is more room.
                Vec3 way = hunt.phathom.position().subtract(hunt.player.position()).multiply(1, 0, 1).normalize();
                Vec3 side = new Vec3(way.z, 0, -way.x);
                run[1] = side.dot(run[0]) > 0 ? side.scale(-1) : side;
            } else if (!warned && !recently) {
                run[1] = null;
            }
            if (run[1] != null && run[0].add(run[1].scale(0.28)).length() < 6.5) run[0] = run[0].add(run[1].scale(0.28));
            hunt.walk(run[0]);
            hunt.face(hunt.phathom.getEyePosition());
        }, () -> {
            int shrieks = hunt.actions().getOrDefault(Action.SHRIEK, 0);
            long woozy = hunt.log.stream().filter(s -> s.woozy > 0).count();
            Tests.LOG.info("PHATHOM sidestep: {} shrieks, {} hit someone who ran", shrieks, woozy);
            helper.assertTrue(shrieks >= 8, "only " + shrieks + " shrieks");
            helper.assertTrue(woozy <= shrieks * 0.6, woozy + " of " + shrieks + " hit");
        });
    }

    /** Only the sleepless, only underground, only in the same cave, and never a crowd. Everything else is the phantom's. */
    @GameTest(template = "pad", batch = "p4", timeoutTicks = 400)
    public static void comesForTheSleepless(GameTestHelper helper) {
        InsomniaTests.defaults();
        Range range = new Range(helper, 0);
        range.own(Cave.carve(range.level, BlockPos.containing(range.origin)));
        ServerPlayer player = range.player(Vec3.ZERO);
        range.level.getServer().setDifficulty(Difficulty.NORMAL, true);
        // The light engine works on its own thread and needs a moment to notice the roof.
        range.run("spawns", 200, () -> {
            for (int i = 0; i < 50 && range.level.getBrightness(LightLayer.SKY, player.blockPosition()) > 0; i++) pause();
        }, () -> {
            helper.assertTrue(PhathomSpawner.underground(range.level, player.blockPosition()), "the cave does not count as underground, sky light "
                    + range.level.getBrightness(LightLayer.SKY, player.blockPosition()));
            player.getStats().setValue(player, Stats.CUSTOM.get(Stats.TIME_SINCE_REST), 60000);
            int rested = 0, sleepless = 0, groups = 0, outside = 0;
            for (int i = 0; i < 200; i++) rested += PhathomSpawner.haunt(range.level, player);
            player.getStats().setValue(player, Stats.CUSTOM.get(Stats.TIME_SINCE_REST), 720000);
            double nearest = 99, furthest = 0;
            long began = System.nanoTime();
            for (int i = 0; i < 40; i++) {
                int came = PhathomSpawner.haunt(range.level, player);
                if (came > 0) groups++;
                sleepless += came;
                var here = range.level.getEntitiesOfClass(Phathom.class, player.getBoundingBox().inflate(64));
                helper.assertTrue(came <= 1 + Difficulty.NORMAL.getId(), came + " in one group");
                int more = 0;
                InsomniaTests.config("mostPhathoms", here.size() + 1);
                try {
                    for (int j = 0; j < 3; j++) more += PhathomSpawner.haunt(range.level, player);
                } finally {
                    InsomniaTests.config("mostPhathoms", null);
                }
                helper.assertTrue(more <= 1, more + " more although only one was allowed");
                if (i % 4 != 3) continue;
                for (Phathom phathom : here) {
                    double distance = phathom.distanceTo(player);
                    nearest = Math.min(nearest, distance);
                    furthest = Math.max(furthest, distance);
                    Vec3 at = phathom.position().subtract(range.origin);
                    helper.assertTrue(at.horizontalDistance() < Cave.REACH + 3 && at.y < Cave.HEIGHT, "outside the cave at " + at);
                    phathom.discard();
                }
            }
            double cost = (System.nanoTime() - began) / 40 / 1.0E6;
            player.moveTo(range.origin.add(0, Cave.HEIGHT + Cave.ROOF + 1, 0));
            for (int i = 0; i < 100; i++) outside += PhathomSpawner.haunt(range.level, player);
            Tests.LOG.info(String.format(Locale.ROOT, "PHATHOM spawns: rested %d, sleepless %d in %d groups from %.1f to %.1f blocks away, on the surface %d, %.1f ms per try", rested, sleepless, groups, nearest, furthest, outside, cost));
            helper.assertTrue(rested == 0 && outside == 0, "came for " + rested + " and " + outside);
            helper.assertTrue(groups >= 8 && nearest >= 10, "groups " + groups + " nearest " + nearest);

            Phathom phathom = PhathomContent.PHATHOM.get().create(range.level);
            Phantom phantom = EntityType.PHANTOM.create(range.level);
            phantom.finalizeSpawn(range.level, range.level.getCurrentDifficultyAt(player.blockPosition()), MobSpawnType.NATURAL, null);
            helper.assertTrue(phathom.getLootTable().equals(phantom.getLootTable()), "drops " + phathom.getLootTable());
            helper.assertTrue(phathom.getMaxHealth() == phantom.getMaxHealth(), "health " + phathom.getMaxHealth());
            helper.assertTrue(phathom.getAttributeValue(Attributes.ATTACK_DAMAGE) == phantom.getAttributeValue(Attributes.ATTACK_DAMAGE), "damage " + phathom.getAttributeValue(Attributes.ATTACK_DAMAGE) + " and " + phantom.getAttributeValue(Attributes.ATTACK_DAMAGE));
            helper.assertTrue(phathom.getType().is(net.minecraft.tags.EntityTypeTags.UNDEAD), "not undead");
        });
    }

    /** A winding tunnel one block wide and two high leaves no room to leap. It still gets through and bites. */
    @GameTest(template = "pad", batch = "p6", timeoutTicks = 1500)
    public static void fitsThroughTunnels(GameTestHelper helper) {
        Range range = new Range(helper, 0);
        for (int x = -4; x <= 24; x++) for (int z = -4; z <= 12; z++) for (int y = 0; y <= 4; y++) {
            boolean tunnel = z == 0 && x >= 0 && x <= 10 || x == 10 && z >= 0 && z <= 8 || z == 8 && x >= 10 && x <= 20;
            if (!tunnel || y > 1) range.block(x, y, z, Blocks.STONE.defaultBlockState());
        }
        ServerPlayer player = range.player(Vec3.ZERO);
        Phathom phathom = range.phathom(new Vec3(20, 0, 8));
        int[] tick = {0, 0, 0};
        range.run("tunnel", 1000, () -> {
            tick[0]++;
            if (player.getHealth() < 20) {
                tick[1]++;
                if (tick[2] == 0) tick[2] = tick[0];
            }
            player.setHealth(20);
        }, () -> {
            Tests.LOG.info("PHATHOM tunnel: first bite after {} ticks, {} bites", tick[2], tick[1]);
            helper.assertTrue(tick[1] >= 2, tick[1] + " bites, it is at " + phathom.position().subtract(range.origin));
        });
    }

    /** Cats keep it off, as they do phantoms. */
    @GameTest(template = "pad", batch = "p7", timeoutTicks = 1600)
    public static void fearsCats(GameTestHelper helper) {
        Hunt hunt = new Hunt(helper, new Vec3(10, 0, 6));
        for (int i = 0; i < 2; i++) {
            Cat cat = EntityType.CAT.create(hunt.range.level);
            cat.moveTo(hunt.range.origin.add(i, 0, 1));
            cat.setNoAi(true);
            hunt.range.level.addFreshEntity(cat);
        }
        hunt.run("cats", 1200, tick -> {
            hunt.walk(Vec3.ZERO);
            hunt.face(hunt.phathom.getEyePosition());
        }, () -> {
            hunt.range.level.getEntitiesOfClass(Cat.class, hunt.player.getBoundingBox().inflate(20)).forEach(Cat::discard);
            // Out of the cats' reach it may still try, so only what happens near them counts.
            long bites = hunt.log.stream().filter(s -> s.lost > 0).count();
            Tests.LOG.info("PHATHOM cats: {} bites, {}", bites, hunt.actions());
            helper.assertTrue(bites == 0, bites + " bites next to two cats");
        });
    }

    /** Its bite is a phantom's bite on every difficulty, scaled the way the game scales every mob's. */
    @GameTest(template = "pad", batch = "p8", timeoutTicks = 400)
    public static void hitsAsHardAsAPhantom(GameTestHelper helper) {
        Range range = new Range(helper, 0);
        ServerPlayer player = range.player(Vec3.ZERO);
        Phathom phathom = range.phathom(new Vec3(40, 0, 0));
        Phantom phantom = range.phantom(new Vec3(-40, 20, 0));
        phathom.setNoAi(true);
        phantom.setNoAi(true);
        // Players cannot be hurt in their first three seconds.
        range.run("difficulty", 80, () -> {
        }, () -> {
            var server = range.level.getServer();
            Difficulty before = range.level.getDifficulty();
            double base = phathom.getAttributeValue(Attributes.ATTACK_DAMAGE);
            Map<Difficulty, String> results = new EnumMap<>(Difficulty.class);
            try {
                for (Difficulty difficulty : new Difficulty[]{Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD}) {
                    server.setDifficulty(difficulty, true);
                    float[] lost = new float[2];
                    for (int i = 0; i < 2; i++) {
                        player.setHealth(20);
                        player.invulnerableTime = 0;
                        if (i == 0) phathom.doHurtTarget(player);
                        else phantom.doHurtTarget(player);
                        lost[i] = 20 - player.getHealth();
                    }
                    double scaled = difficulty == Difficulty.EASY ? Math.min(base / 2 + 1, base) : difficulty == Difficulty.HARD ? base * 1.5 : base;
                    results.put(difficulty, "phathom " + lost[0] + " phantom " + lost[1]);
                    helper.assertTrue(lost[0] == lost[1], difficulty + ": " + results.get(difficulty));
                    helper.assertTrue(Math.abs(lost[0] - scaled) < 1.0E-4, difficulty + ": " + lost[0] + " instead of " + scaled);
                }
            } finally {
                server.setDifficulty(before, true);
            }
            Tests.LOG.info("PHATHOM damage: {}", results);
        });
    }

    /** Take away what it hangs from and it falls. */
    @GameTest(template = "pad", batch = "p5", timeoutTicks = 200)
    public static void fallsWithoutAWall(GameTestHelper helper) {
        Range range = new Range(helper, 0);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) range.block(x, 8, z, Blocks.STONE.defaultBlockState());
        Phathom phathom = range.phathom(new Vec3(0, 7.08, 0));
        var tag = phathom.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        tag.putString("Surface", "up");
        phathom.load(tag);
        double[] height = new double[1], lowest = {99};
        int[] tick = {0};
        range.run("falls", 60, () -> {
            tick[0]++;
            if (tick[0] > 10) lowest[0] = Math.min(lowest[0], phathom.getY() - range.origin.y);
            if (tick[0] == 10) {
                height[0] = phathom.getY() - range.origin.y;
                for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) range.block(x, 8, z, Blocks.AIR.defaultBlockState());
            }
        }, () -> {
            helper.assertTrue(height[0] > 7, "did not hang on, at " + height[0]);
            helper.assertTrue(lowest[0] < 1, "never fell below " + lowest[0]);
            helper.assertTrue(phathom.getHealth() == 20, "hurt by the fall");
        });
    }
}
