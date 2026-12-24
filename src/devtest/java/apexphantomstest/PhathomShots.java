package apexphantomstest;

import io.github.ashrielv.apexphantoms.phathom.Phathom;
import io.github.ashrielv.apexphantoms.phathom.Phathom.Action;
import io.github.ashrielv.apexphantoms.phathom.PhathomContent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * With -Dapex_phantoms.shots=phathomPoses: a real client in a cave photographs phathoms that hold still, then measures the woozy camera.
 * With phathomHunt it follows one that is hunting.
 */
final class PhathomShots {
    private static final Minecraft MC = Minecraft.getInstance();
    /** Two sessions that can run side by side: one for the poses and the woozy camera, one for the hunt. */
    private static final boolean HUNTING = "phathomHunt".equals(System.getProperty("apex_phantoms.shots"));
    private static final int START = 70, POSED = 220, HUNTED = 620;
    private static final int FLOOR = -60;
    /** Name, where it stands, the surface, its yaw, and where the camera is relative to it. */
    private record Subject(String name, Vec3 at, String surface, float yaw, Vec3 camera) {
    }

    private int waited;
    private static final Subject[] SUBJECTS = {
            new Subject("front", new Vec3(60.5, FLOOR, 0.5), "down", 0, new Vec3(0, 0.5, 3)),
            new Subject("side", new Vec3(60.5, FLOOR, 0.5), "down", 0, new Vec3(3, 0.4, 0)),
            new Subject("corner", new Vec3(60.5, FLOOR, 0.5), "down", 0, new Vec3(1.9, 1.3, 1.9)),
            new Subject("behind", new Vec3(60.5, FLOOR, 0.5), "down", 0, new Vec3(-1.7, 1.2, -2.2)),
            new Subject("top", new Vec3(60.5, FLOOR, 0.5), "down", 0, new Vec3(0.02, 3.2, 0.3)),
            new Subject("wall", new Vec3(64.5, FLOOR + 5, 3.53), "south", 200, new Vec3(-1.6, -0.6, -2.6)),
            new Subject("wallside", new Vec3(64.5, FLOOR + 5, 3.53), "south", 200, new Vec3(-3, 0, -0.2)),
            new Subject("ceiling", new Vec3(56.5, FLOOR + 7.08, 2), "up", 150, new Vec3(-2, -0.9, -2.3)),
            new Subject("ceilingside", new Vec3(56.5, FLOOR + 7.08, 2), "up", 150, new Vec3(-3, 0.1, 1.2)),
    };

    private boolean creating;
    private int tick = -1, settle = 60, shots;
    private ArmorStand camera;
    private Vec3 eye = Vec3.ZERO;
    private Action lastAction = Action.NONE;
    private int woozyTimes;
    private boolean wasWoozy;

    static boolean start() {
        if (!HUNTING && !"phathomPoses".equals(System.getProperty("apex_phantoms.shots"))) return false;
        PhathomShots shots = new PhathomShots();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> shots.tick());
        Heard.listen();
        return true;
    }

    private void command(String command) {
        MC.player.connection.sendCommand(command);
    }

    private void tick() {
        if (MC.player == null || MC.level == null) {
            if (!this.creating && MC.screen instanceof TitleScreen && MC.getOverlay() == null) {
                this.creating = true;
                Shots.createWorld();
            }
            return;
        }
        if (this.settle-- > 0) return;
        this.tick++;
        MC.options.pauseOnLostFocus = false;
        MC.options.renderDistance().set(6);
        MC.options.hideGui = HUNTING || this.tick < POSED;
        if (MC.screen != null) MC.setScreen(null);
        if (this.tick == 0) this.build();
        if (this.tick < START) return;
        // A busy computer can take its time to build the cave and to bring in what is to be photographed.
        if (this.waiting() && this.waited++ < 1200) {
            this.tick--;
            return;
        }
        if (HUNTING) this.hunt(this.tick - START);
        else if (this.tick < POSED) this.gallery(this.tick - START);
        else this.woozy(this.tick - POSED);
    }

    private boolean waiting() {
        if (this.tick == START) return !MC.level.getBlockState(new BlockPos(HUNTING ? 60 : 64, HUNTING ? FLOOR - 1 : FLOOR + 5, HUNTING ? 0 : 5)).is(BlockTags.BASE_STONE_OVERWORLD);
        int now = this.tick - START, index = now / 15;
        if (HUNTING || this.tick >= POSED || index >= SUBJECTS.length || now % 15 != 2) return false;
        Phathom phathom = phathom();
        return phathom == null || phathom.position().distanceTo(SUBJECTS[index].at) > 0.5;
    }

    private void build() {
        for (String rule : new String[]{"doMobSpawning false", "doDaylightCycle false", "sendCommandFeedback false", "doInsomnia false"}) this.command("gamerule " + rule);
        this.command("time set 18000");
        this.command("kill @e[type=!player]");
        this.command("gamemode survival");
        this.command("effect give @s minecraft:regeneration infinite 10 true");
        this.command("effect give @s minecraft:resistance infinite 3 true");
        this.command("effect give @s minecraft:night_vision infinite 0 true");
        this.command("tp @s " + (HUNTING ? "60.5 " + FLOOR + " 0.5" : "60.5 " + FLOOR + " -9.5"));
        var server = MC.getSingleplayerServer();
        server.execute(() -> {
            Cave.carve(server.overworld(), new BlockPos(60, FLOOR, 0));
            if (HUNTING) return;
            // A flat wall to the south, with a shelf to hang from.
            for (int x = 54; x <= 66; x++) for (int y = 0; y < 9; y++) for (int z = 4; z <= 6; z++) server.overworld().setBlock(new BlockPos(x, FLOOR + y, z), Blocks.STONE.defaultBlockState(), 2);
            for (int x = 54; x <= 59; x++) for (int z = 0; z < 4; z++) server.overworld().setBlock(new BlockPos(x, FLOOR + 8, z), Blocks.STONE.defaultBlockState(), 2);
        });
    }

    private void look(Vec3 from, Vec3 at) {
        if (this.camera == null) {
            this.camera = new ArmorStand(EntityType.ARMOR_STAND, MC.level);
            this.camera.setPos(from);
            this.eye = from;
        }
        Vec3 last = this.eye;
        this.eye = from;
        double height = this.camera.getEyeHeight();
        this.camera.setPos(from.x, from.y - height, from.z);
        this.camera.xo = this.camera.xOld = last.x;
        this.camera.yo = this.camera.yOld = last.y - height;
        this.camera.zo = this.camera.zOld = last.z;
        Vec3 way = at.subtract(from);
        this.camera.yRotO = this.camera.getYRot();
        this.camera.xRotO = this.camera.getXRot();
        this.camera.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        this.camera.setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
        this.camera.yHeadRot = this.camera.yHeadRotO = this.camera.getYRot();
        this.camera.yRotO = this.camera.getYRot();
        this.camera.xRotO = this.camera.getXRot();
        MC.setCameraEntity(this.camera);
        MC.options.setCameraType(CameraType.FIRST_PERSON);
        MC.options.fov().set(50);
    }

    private void gallery(int now) {
        int each = 15, index = now / each, step = now % each;
        if (index >= SUBJECTS.length) return;
        Subject subject = SUBJECTS[index];
        boolean fresh = index == 0 || !SUBJECTS[index - 1].at.equals(subject.at);
        if (step == 0 && fresh) {
            this.command("kill @e[type=apex_phantoms:phathom]");
            this.command(String.format(Locale.ROOT, "summon apex_phantoms:phathom %.2f %.2f %.2f {NoAI:1b,Surface:\"%s\",Rotation:[%.1ff,0f]}", subject.at.x, subject.at.y, subject.at.z, subject.surface, subject.yaw));
        }
        Vec3 middle = subject.at.add(0, 0.45, 0);
        this.look(middle.add(subject.camera), middle);
        if (step == each - 1) this.shoot("a_" + subject.name);
    }

    private void hunt(int now) {
        if (now == 0) this.command("summon apex_phantoms:phathom 72 -58 8");
        Phathom phathom = phathom();
        if (phathom == null) {
            if (now > 20) Tests.LOG.info("CLIENT no phathom at {}", now);
            this.look(new Vec3(60, FLOOR + 3, 0), new Vec3(70, FLOOR + 3, 5));
            return;
        }
        // From between it and its prey, but not too close.
        Vec3 at = phathom.center(), way = MC.player.getEyePosition().add(0, 1.5, 0).subtract(at);
        Vec3 side = new Vec3(way.z, 0, -way.x).normalize();
        Action action = phathom.action();
        // A shriek is best seen from the side.
        boolean shriek = action == Action.SHRIEK;
        Vec3 focus = shriek ? at.add(way.scale(0.3)) : at;
        Vec3 from = shriek ? focus.add(side.scale(6)).add(0, 1.5, 0) : at.add(way.normalize().scale(Math.min(3.6, way.length() * 0.7))).add(side.scale(1.6));
        from = this.eye.distanceTo(from) > 12 || action != this.lastAction && shriek ? from : this.eye.lerp(from, 0.5);
        HitResult rock = MC.level.clip(new ClipContext(focus, from, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, phathom));
        if (rock.getType() != HitResult.Type.MISS) from = rock.getLocation().lerp(focus, 0.1);
        this.look(from, focus);
        if (action != this.lastAction) Tests.LOG.info("CLIENT {} {} from {} to {}", this.tick, action, phathom.surface(), phathom.landing());
        this.lastAction = action;
        boolean woozy = MC.player.hasEffect(PhathomContent.WOOZY);
        if (woozy && !this.wasWoozy) Tests.LOG.info("CLIENT {} woozy number {} for {} ticks", this.tick, ++this.woozyTimes, MC.player.getEffect(PhathomContent.WOOZY).getDuration());
        this.wasWoozy = woozy;
        // With the camera elsewhere the client keeps the player's view to itself, so the server is told directly.
        var server = MC.getSingleplayerServer();
        Vec3 eyes = now % 260 < 110 ? phathom.getEyePosition() : MC.player.getEyePosition().add(Vec3.directionFromRotation(0, now * 3));
        server.execute(() -> server.getPlayerList().getPlayers().forEach(player -> player.lookAt(EntityAnchorArgument.Anchor.EYES, eyes)));
        if (action != Action.NONE && this.tick % 3 == 0 || this.tick % 40 == 0) this.shoot("b_" + action.name().toLowerCase(Locale.ROOT));
        if (this.tick == HUNTED) this.finish();
    }

    private void woozy(int now) {
        if (now == 0) {
            MC.options.keyUp.setDown(false);
            this.command("kill @e[type=apex_phantoms:phathom]");
            this.command("effect clear @s");
            MC.setCameraEntity(MC.player);
        }
        if (now == 20) this.measure("clear-headed");
        if (now == 25) {
            this.command("effect give @s apex_phantoms:woozy 8");
            this.command("effect give @s minecraft:night_vision 60 0 true");
        }
        if (now == 40) this.shoot("c_woozy");
        if (now == 45) this.measure("woozy");
        if (now == 60) this.finish();
    }

    private void finish() {
        Heard.report();
        Tests.LOG.info("CLIENT DONE shots {}, smooth camera setting still {}", this.shots, MC.options.smoothCamera);
        MC.stop();
    }

    /** Pushes the mouse once and logs how the view turns over the next frames. */
    private void measure(String name) {
        try {
            Field push = MouseHandler.class.getDeclaredField("accumulatedDX");
            Method turn = MouseHandler.class.getDeclaredMethod("turnPlayer", double.class);
            push.setAccessible(true);
            turn.setAccessible(true);
            float start = MC.player.getYRot();
            StringBuilder turned = new StringBuilder();
            for (int frame = 0; frame < 40; frame++) {
                push.setDouble(MC.mouseHandler, frame == 0 ? 300 : 0);
                turn.invoke(MC.mouseHandler, 1 / 60.0);
                if (frame < 4 || frame % 6 == 0 || frame == 39) turned.append(String.format(Locale.ROOT, " %d:%.1f", frame, MC.player.getYRot() - start));
            }
            push.setDouble(MC.mouseHandler, 0);
            Tests.LOG.info("CLIENT {} view after one push, degrees by frame:{}", name, turned);
        } catch (ReflectiveOperationException e) {
            Tests.LOG.error("CLIENT cannot measure", e);
        }
    }

    private void shoot(String name) {
        this.shots++;
        Screenshot.grab(MC.gameDirectory, "%s_%04d.png".formatted(name, this.tick), MC.getMainRenderTarget(), message -> {
        });
    }

    private static Phathom phathom() {
        for (Entity entity : MC.level.entitiesForRendering()) if (entity instanceof Phathom phathom && phathom.isAlive()) return phathom;
        return null;
    }
}
