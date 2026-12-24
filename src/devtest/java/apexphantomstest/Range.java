package apexphantomstest;

import com.mojang.authlib.GameProfile;
import io.github.ashrielv.apexphantoms.ApexPhantom;
import io.github.ashrielv.apexphantoms.ai.PhantomBrain;
import io.github.ashrielv.apexphantoms.phathom.Phathom;
import io.github.ashrielv.apexphantoms.phathom.PhathomContent;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** An open stretch of night sky, players that go where they are told, and a recorder that logs one phantom every tick. */
final class Range {
    record Sample(int tick, PhantomBrain.State state, String shape, Vec3 phantom, Vec3 velocity, Vec3 forward, Vec3 up, Vec3 player, Vec3 playerVelocity,
                  boolean shriek, float health, boolean gliding) {
        double distance() {
            return this.phantom.distanceTo(this.player);
        }

        double speed() {
            return this.velocity.length();
        }
    }

    final GameTestHelper helper;
    final ServerLevel level;
    final Vec3 origin;
    final List<Sample> samples = new ArrayList<>();
    private final List<ServerPlayer> players = new ArrayList<>();
    private final List<Entity> phantoms = new ArrayList<>();
    private final List<BlockPos> built = new ArrayList<>();
    private final int fromChunkX, toChunkX, fromChunkZ, toChunkZ;
    private boolean wasBoosting;

    /** @param length how far east of the test the area reaches, in blocks */
    Range(GameTestHelper helper, int length) {
        this.helper = helper;
        this.level = helper.getLevel();
        this.level.setDayTime(18000);
        this.level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, this.level.getServer());
        BlockPos pad = helper.absolutePos(BlockPos.ZERO).offset(0, 0, 200);
        this.fromChunkX = (pad.getX() - 112) >> 4;
        this.toChunkX = (pad.getX() + length + 112) >> 4;
        this.fromChunkZ = (pad.getZ() - 112) >> 4;
        this.toChunkZ = (pad.getZ() + 112) >> 4;
        for (int x = this.fromChunkX; x <= this.toChunkX; x++) for (int z = this.fromChunkZ; z <= this.toChunkZ; z++) this.level.setChunkForced(x, z, true);
        for (int x = this.fromChunkX; x <= this.toChunkX; x++) for (int z = this.fromChunkZ; z <= this.toChunkZ; z++) this.level.getChunk(x, z);
        this.origin = new Vec3(pad.getX() + 0.5, this.level.getHeight(Heightmap.Types.MOTION_BLOCKING, pad.getX(), pad.getZ()), pad.getZ() + 0.5);
    }

    ServerPlayer player(Vec3 offset) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "pilot" + this.players.size()), false);
        ServerPlayer player = new ServerPlayer(this.level.getServer(), this.level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        this.level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
        this.players.add(player);
        this.stand(player, offset);
        return player;
    }

    void stand(ServerPlayer player, Vec3 offset) {
        player.moveTo(this.origin.add(offset));
        player.setOnGround(true);
        player.setKnownMovement(Vec3.ZERO);
        player.setDeltaMovement(Vec3.ZERO);
    }

    /** Moves a player through the air for one tick, the way a client's movement packets would. */
    void glide(ServerPlayer player, Vec3 velocity) {
        player.setOnGround(false);
        player.setPos(player.position().add(velocity));
        player.setKnownMovement(velocity);
        player.setDeltaMovement(velocity);
        Vec3 look = velocity.normalize();
        player.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
        player.setXRot((float) -Math.toDegrees(Math.asin(look.y)));
    }

    Phantom phantom(Vec3 offset) {
        Phantom phantom = EntityType.PHANTOM.create(this.level);
        phantom.moveTo(this.origin.add(offset));
        phantom.finalizeSpawn(this.level, this.level.getCurrentDifficultyAt(phantom.blockPosition()), MobSpawnType.NATURAL, null);
        this.level.addFreshEntity(phantom);
        this.phantoms.add(phantom);
        return phantom;
    }

    Phathom phathom(Vec3 offset) {
        Phathom phathom = PhathomContent.PHATHOM.get().create(this.level);
        phathom.moveTo(this.origin.add(offset));
        phathom.finalizeSpawn(this.level, this.level.getCurrentDifficultyAt(phathom.blockPosition()), MobSpawnType.NATURAL, null);
        this.level.addFreshEntity(phathom);
        this.phantoms.add(phathom);
        return phathom;
    }

    /** Blocks to take away again afterwards. */
    void own(List<BlockPos> blocks) {
        this.built.addAll(blocks);
    }

    static PhantomBrain brain(Phantom phantom) {
        return ((ApexPhantom) phantom).apex$brain();
    }

    void block(int x, int y, int z, BlockState state) {
        BlockPos pos = BlockPos.containing(this.origin).offset(x, y, z);
        this.level.setBlock(pos, state, 3);
        this.built.add(pos);
    }

    Sample record(Phantom phantom, ServerPlayer player) {
        PhantomBrain brain = brain(phantom);
        boolean boosting = brain.boosting();
        Sample sample = new Sample(this.samples.size(), brain.state(), String.valueOf(brain.diveShape()), phantom.position(), phantom.getDeltaMovement(),
                brain.forward(), brain.up(), player.position(), player.getKnownMovement(), boosting && !this.wasBoosting, player.getHealth(), player.isFallFlying());
        this.wasBoosting = boosting;
        this.samples.add(sample);
        return sample;
    }

    void save(String name) {
        StringBuilder csv = new StringBuilder("tick,state,shape,x,y,z,speed,fx,fy,fz,ux,uy,uz,px,py,pz,pspeed,distance,shriek,health,gliding\n");
        for (Sample s : this.samples) {
            Vec3 at = s.phantom.subtract(this.origin), player = s.player.subtract(this.origin);
            csv.append(String.format(Locale.ROOT, "%d,%s,%s,%.2f,%.2f,%.2f,%.3f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.3f,%.2f,%d,%.1f,%d%n", s.tick, s.state, s.shape,
                    at.x, at.y, at.z, s.speed(), s.forward.x, s.forward.y, s.forward.z, s.up.x, s.up.y, s.up.z, player.x, player.y, player.z, s.playerVelocity.length(),
                    s.distance(), s.shriek ? 1 : 0, s.health, s.gliding ? 1 : 0));
        }
        try {
            Files.createDirectories(Path.of("flights"));
            Files.writeString(Path.of("flights", name + ".csv"), csv);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Leaves nothing behind for the next test to trip over. */
    void clear() {
        this.phantoms.forEach(Entity::discard);
        this.players.forEach(player -> this.level.getServer().getPlayerList().remove(player));
        this.built.forEach(pos -> this.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3));
        for (int x = this.fromChunkX; x <= this.toChunkX; x++) for (int z = this.fromChunkZ; z <= this.toChunkZ; z++) this.level.setChunkForced(x, z, false);
    }

    /** Runs {@code tick} every tick, then {@code check}, and cleans up however it ends. */
    void run(String name, int ticks, Runnable tick, Runnable check) {
        int[] count = {0};
        boolean[] done = {false};
        this.helper.onEachTick(() -> {
            if (done[0]) return;
            try {
                tick.run();
                if (++count[0] < ticks) return;
                check.run();
                this.finish(name, done);
                this.helper.succeed();
            } catch (RuntimeException e) {
                this.finish(name, done);
                throw e;
            }
        });
    }

    private void finish(String name, boolean[] done) {
        done[0] = true;
        if (!this.samples.isEmpty()) this.save(name);
        this.clear();
    }
}
