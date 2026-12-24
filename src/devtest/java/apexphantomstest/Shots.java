package apexphantomstest;

import io.github.ashrielv.apexphantoms.ApexPhantom;
import io.github.ashrielv.apexphantoms.ai.PhantomBrain;
import io.github.ashrielv.apexphantoms.flight.PlayerFlight;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Locale;

/**
 * With -Dapex_phantoms.shots=shots: a real client flies a real elytra over a flat world with a phantom after it, looks back at it,
 * takes screenshots and logs both ends of the connection every tick. Then it stands on the ground and gets dive bombed.
 */
@Mod(value = "apex_phantoms_devtest", dist = Dist.CLIENT)
public final class Shots {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int TAKE_OFF = 60, ROCKETS = 170, GROUND = 520, END = 800;

    private boolean creating;
    private int tick = -1;
    private int settle = 60;
    private boolean watch = true;
    private boolean wasGliding;
    private int cuts;
    private int reopened;
    private int shots;

    public Shots() {
        if (PhathomShots.start() || !"shots".equals(System.getProperty("apex_phantoms.shots"))) return;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> this.tick());
        NeoForge.EVENT_BUS.addListener(this::aimCamera);
        Heard.listen();
    }

    private void command(String command) {
        MC.player.connection.sendCommand(command);
    }

    private void tick() {
        if (MC.player == null || MC.level == null) {
            if (!this.creating && MC.screen instanceof TitleScreen && MC.getOverlay() == null) {
                this.creating = true;
                createWorld();
            }
            return;
        }
        if (this.settle-- > 0) return;
        this.tick++;
        MC.options.pauseOnLostFocus = false;
        MC.options.hideGui = true;
        MC.options.renderDistance().set(8);
        if (MC.screen != null) MC.setScreen(null);

        if (this.tick == 0) {
            for (String rule : new String[]{"doMobSpawning false", "doDaylightCycle false", "sendCommandFeedback false", "doImmediateRespawn true"}) this.command("gamerule " + rule);
            this.command("time set 13000");
            this.command("kill @e[type=!player]");
            this.command("gamemode survival");
            this.command("item replace entity @s armor.chest with minecraft:elytra");
            this.command("item replace entity @s weapon.mainhand with minecraft:firework_rocket[fireworks={flight_duration:1}] 64");
            this.command("effect give @s minecraft:regeneration infinite 10 true");
            this.command("effect give @s minecraft:resistance infinite 3 true");
            this.command("tp @s 0 60 0 -90 0");
        }
        if (this.tick == 5) this.command("summon minecraft:phantom -34 40 10 {Rotation:[-90f,0f]}");
        if (this.tick < GROUND) this.fly();
        else this.stand();
        this.log();
        if (this.tick >= END) {
            Heard.report();
            Tests.LOG.info("CLIENT DONE cuts {} reopened {} shots {}", this.cuts, this.reopened, this.shots);
            MC.stop();
        }
    }

    private void fly() {
        var player = MC.player;
        player.setYRot(-90 + 25 * (float) Math.sin(this.tick / 45.0));
        player.setXRot(this.tick < ROCKETS ? 6 : player.getY() < 70 ? -12 : 0);
        boolean gliding = player.isFallFlying();
        if (this.wasGliding && !gliding && this.tick > 20) {
            this.cuts++;
            Tests.LOG.info("CLIENT wings folded at {}", this.tick);
        } else if (!this.wasGliding && gliding) {
            if (this.cuts > 0) this.reopened++;
            Tests.LOG.info("CLIENT gliding at {}", this.tick);
        }
        this.wasGliding = gliding;
        // Tap jump until the wings open, like a player would.
        MC.options.keyJump.setDown(!gliding && this.tick > 8 && this.tick % 14 < 7);
        if (gliding && this.tick >= ROCKETS && this.tick % 45 == 0) MC.gameMode.useItem(player, net.minecraft.world.InteractionHand.MAIN_HAND);
        Phantom phantom = phantom();
        if (phantom == null) return;
        boolean close = phantom.distanceTo(player) < 14;
        var server = MC.getSingleplayerServer();
        boolean boosting = server != null && server.overworld().getEntity(phantom.getId()) instanceof Phantom real && ((ApexPhantom) real).apex$brain().boosting();
        if (this.tick > TAKE_OFF && this.tick % (close ? 8 : boosting ? 4 : 60) == 0) this.shoot("chase");
    }

    private void stand() {
        int now = this.tick - GROUND;
        MC.options.keyJump.setDown(false);
        if (now == 0) {
            this.command("kill @e[type=minecraft:phantom]");
            this.command("execute at @s run tp @s ~ -60 ~ 0 -50");
        }
        if (now == 20) this.command("execute at @s run summon minecraft:phantom ~8 ~26 ~18 {Rotation:[180f,0f]}");
        if (now > 20 && now % 100 == 40) this.shoot("circle");
        Phantom phantom = phantom();
        if (phantom == null || phantom.distanceTo(MC.player) > 26) return;
        if (now % 3 == 0) this.shoot("ground");
    }

    private void shoot(String name) {
        this.shots++;
        String file = "%s_%03d.png".formatted(name, this.tick);
        Screenshot.grab(MC.gameDirectory, file, MC.getMainRenderTarget(), message -> {
        });
    }

    /** Looks at the phantom from the player's position without turning the player. */
    private void aimCamera(ViewportEvent.ComputeCameraAngles event) {
        Phantom phantom = phantom();
        if (!this.watch || phantom == null || this.tick < 0) return;
        MC.options.setCameraType(CameraType.FIRST_PERSON);
        Vec3 way = phantom.getPosition((float) event.getPartialTick()).subtract(event.getCamera().getPosition());
        event.setYaw((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        event.setPitch((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
    }

    private static Phantom phantom() {
        if (MC.level == null) return null;
        for (Entity entity : MC.level.entitiesForRendering()) if (entity instanceof Phantom phantom && phantom.isAlive()) return phantom;
        return null;
    }

    private void log() {
        Phantom seen = phantom();
        var server = MC.getSingleplayerServer();
        if (seen == null || server == null || !(server.overworld().getEntity(seen.getId()) instanceof Phantom real)) return;
        ServerPlayer pilot = server.getPlayerList().getPlayer(MC.player.getUUID());
        PhantomBrain brain = ((ApexPhantom) real).apex$brain();
        PlayerFlight flight = PlayerFlight.of(pilot);
        if (this.tick % 5 == 0) Tests.LOG.info(String.format(Locale.ROOT, "TRACE %d %s phantom %.2f player %.2f real %.2f dist %.1f impulses %d gliding %b boosting %b drawn-off-by %.2f py %.1f health %.0f", this.tick, brain.state(),
                real.getDeltaMovement().length(), flight.velocity().length(), MC.player.getDeltaMovement().length(), seen.distanceTo(MC.player), flight.impulses(), flight.gliding(), brain.boosting(),
                seen.position().distanceTo(real.position()), MC.player.getY(), MC.player.getHealth()));
    }

    static void createWorld() {
        MC.createWorldOpenFlows().createFreshLevel("shots", new LevelSettings("shots", GameType.CREATIVE, false, Difficulty.NORMAL,
                        true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), MC.screen);
    }
}
