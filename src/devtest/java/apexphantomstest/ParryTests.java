package apexphantomstest;

import io.github.ashrielv.apexphantoms.phathom.Phathom;
import io.github.ashrielv.apexphantoms.phathom.PhathomContent;
import io.github.ashrielv.apexphantoms.phathom.SonicShriek;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.util.UUID;
import java.util.function.Consumer;

/** A shriek is a projectile: it hits without doing damage, shields stop it, and mods that parry projectiles can send it back. */
@GameTestHolder("apex_phantoms_rules")
@PrefixGameTestTemplate(false)
public final class ParryTests {
    private ParryTests() {
    }

    /** One shriek at someone who stands still, ten blocks away and looking at the phathom. */
    private static final class Shot {
        static final int READY = 80, OVER = 130;
        final GameTestHelper helper;
        final Range range;
        final ServerPlayer player;
        final Phathom phathom;
        SonicShriek shriek;
        int tick, asked, touched, returned;
        float healthLost, claimed;
        boolean parry;
        private final Consumer<LivingIncomingDamageEvent> incoming = this::incoming;
        private final Consumer<LivingDamageEvent.Post> hurt = this::hurt;

        Shot(GameTestHelper helper) {
            this.helper = helper;
            this.range = new Range(helper, 0);
            this.player = this.range.player(Vec3.ZERO);
            this.phathom = this.range.phathom(new Vec3(0, 0, 10));
            this.phathom.setNoAi(true);
            this.player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, LivingIncomingDamageEvent.class, this.incoming);
            NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, this.hurt);
        }

        private void incoming(LivingIncomingDamageEvent event) {
            if (event.getEntity() != this.player || !(event.getSource().getDirectEntity() instanceof Projectile projectile)) return;
            this.asked++;
            this.claimed = event.getAmount();
            this.helper.assertTrue(event.getSource().is(DamageTypeTags.IS_PROJECTILE) && event.getSource().getEntity() == this.phathom, "not a phathom's projectile");
            if (!this.parry) return;
            // What Parry It! does with projectiles it knows nothing about.
            event.setCanceled(true);
            Vec3 look = this.player.getLookAngle();
            projectile.shoot(look.x, look.y, look.z, 2, 0);
            projectile.setOwner(this.player);
        }

        private void hurt(LivingDamageEvent.Post event) {
            if (!(event.getSource().getDirectEntity() instanceof SonicShriek)) return;
            this.healthLost += event.getNewDamage();
            if (event.getEntity() == this.player) this.touched++;
            if (event.getEntity() == this.phathom) this.returned++;
        }

        void run(String name, Runnable prepare, Runnable each, Runnable check) {
            this.range.run(name, OVER, () -> {
                // Players cannot be hurt in their first three seconds.
                if (++this.tick < READY) return;
                this.player.lookAt(EntityAnchorArgument.Anchor.EYES, this.phathom.getBoundingBox().getCenter());
                if (this.tick == READY) {
                    prepare.run();
                    Vec3 mouth = this.phathom.getEyePosition();
                    this.shriek = new SonicShriek(this.phathom, mouth, this.player.getBoundingBox().getCenter().subtract(mouth).normalize());
                    this.range.level.addFreshEntity(this.shriek);
                }
                each.run();
            }, () -> {
                NeoForge.EVENT_BUS.unregister(this.incoming);
                NeoForge.EVENT_BUS.unregister(this.hurt);
                Tests.LOG.info("PHATHOM parry, {}: asked {} times for {}, touched {}, returned {}, woozy {}, health {} and {}, shriek gone {}", name, this.asked, this.claimed, this.touched,
                        this.returned, this.woozy(), this.player.getHealth(), this.phathom.getHealth(), this.shriek.isRemoved());
                this.helper.assertTrue(this.healthLost == 0 && this.player.getHealth() == 20 && this.phathom.getHealth() == this.phathom.getMaxHealth(), "it did damage");
                this.helper.assertTrue(this.player.getItemBySlot(EquipmentSlot.HEAD).getDamageValue() == 0, "it wore out armor");
                this.helper.assertTrue(this.shriek.isRemoved(), "the shriek never ended");
                check.run();
            });
        }

        int woozy() {
            var effect = this.player.getEffect(PhathomContent.WOOZY);
            return effect == null ? 0 : effect.getDuration();
        }

        void expect(int asked, int touched, int returned, boolean woozy) {
            this.helper.assertTrue(this.asked == asked && this.touched == touched && this.returned == returned && this.woozy() > 0 == woozy,
                    "asked " + this.asked + " touched " + this.touched + " returned " + this.returned + " woozy " + this.woozy());
        }
    }

    private static void set(LivingEntity entity, String name, Object value) {
        try {
            Field field = LivingEntity.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(entity, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(template = "pad", batch = "q1", timeoutTicks = 300)
    public static void shriekTouchesWithoutDamage(GameTestHelper helper) {
        Shot shot = new Shot(helper);
        shot.run("nothing done", () -> {
        }, () -> {
        }, () -> shot.expect(1, 1, 0, true));
    }

    /** Somebody else's bite a moment ago does not protect from it, and it does not protect from the next bite. */
    @GameTest(template = "pad", batch = "q2", timeoutTicks = 300)
    public static void shriekIgnoresInvulnerableTime(GameTestHelper helper) {
        Shot shot = new Shot(helper);
        int[] left = {0};
        shot.run("just bitten", () -> {
        }, () -> {
            if (shot.touched == 0) {
                shot.player.invulnerableTime = 15;
                set(shot.player, "lastHurt", 5F);
            } else if (left[0] == 0) {
                left[0] = shot.player.invulnerableTime;
                // Weaker than the bite before the shriek, so it must not get through yet.
                shot.player.invulnerableTime = 15;
                shot.player.hurt(shot.player.damageSources().mobAttack(shot.phathom), 3);
            }
        }, () -> {
            shot.expect(1, 1, 0, true);
            helper.assertTrue(left[0] <= 15, "protected for " + left[0] + " ticks by a shriek");
        });
    }

    @GameTest(template = "pad", batch = "q3", timeoutTicks = 300)
    public static void shieldStopsShriek(GameTestHelper helper) {
        Shot shot = new Shot(helper);
        shot.run("behind a shield", () -> {
            shot.player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
            shot.player.startUsingItem(InteractionHand.OFF_HAND);
            set(shot.player, "useItemRemaining", shot.player.getUseItemRemainingTicks() - 20);
        }, () -> {
        }, () -> {
            // The game reports a blocked hit as one that did no damage.
            shot.expect(1, 1, 0, false);
            helper.assertTrue(shot.shriek.getZ() > shot.player.getZ(), "it went through the shield");
        });
    }

    @GameTest(template = "pad", batch = "q4", timeoutTicks = 300)
    public static void creativePlayersDoNotMind(GameTestHelper helper) {
        Shot shot = new Shot(helper);
        shot.run("creative", () -> shot.player.setGameMode(GameType.CREATIVE), () -> {
        }, () -> shot.expect(0, 0, 0, false));
    }

    @GameTest(template = "pad", batch = "q5", timeoutTicks = 300)
    public static void parriedShriekFliesBack(GameTestHelper helper) {
        Shot shot = new Shot(helper);
        shot.parry = true;
        shot.run("parried", () -> {
        }, () -> {
        }, () -> shot.expect(1, 0, 1, false));
    }

    /** The same with the real mod, if its jar is in run/rules-tests/mods. */
    @GameTest(template = "pad", batch = "q6", timeoutTicks = 300)
    public static void parryItSendsShriekBack(GameTestHelper helper) {
        if (!ModList.get().isLoaded("parry")) {
            Tests.LOG.info("PHATHOM parry: Parry It! is not installed, skipped");
            helper.succeed();
            return;
        }
        Shot shot = new Shot(helper);
        boolean[] pressed = {false};
        shot.run("Parry It!", () -> {
        }, () -> {
            if (pressed[0] || shot.shriek.distanceTo(shot.player) > 4) return;
            pressed[0] = true;
            try {
                Object started = Class.forName("com.spec.parrymod.ParryState").getMethod("tryStartParry", UUID.class, long.class, float.class, float.class)
                        .invoke(null, shot.player.getUUID(), shot.range.level.getGameTime(), 0F, 0F);
                helper.assertTrue((boolean) started, "the parry did not start");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }, () -> {
            helper.assertTrue(shot.shriek.getOwner() == shot.player, "the shriek does not belong to the player");
            shot.expect(1, 0, 1, false);
        });
    }
}
