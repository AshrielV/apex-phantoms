package io.github.ashrielv.apexphantoms.network;

import io.github.ashrielv.apexphantoms.ApexPhantom;
import io.github.ashrielv.apexphantoms.ApexPhantoms;
import io.github.ashrielv.apexphantoms.flight.Wings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Quaternionf;

/**
 * Where a phantom is and how it is oriented, sent every tick to everyone tracking it.
 * Vanilla sends mob movement every third tick, with no roll and coarse angles, which is not enough for this.
 *
 * @param rings sonic rings to leave behind, above zero only on the tick of a shriek
 */
public record PhantomFlightPayload(int entity, Vec3 position, Vec3 velocity, Quaternionf orientation, Wings wings, int rings) implements CustomPacketPayload {
    public static final Type<PhantomFlightPayload> TYPE = new Type<>(ApexPhantoms.id("phantom_flight"));
    public static final StreamCodec<FriendlyByteBuf, PhantomFlightPayload> CODEC = StreamCodec.ofMember(PhantomFlightPayload::write, PhantomFlightPayload::read);

    private void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.entity);
        buffer.writeVec3(this.position);
        buffer.writeVector3f(this.velocity.toVector3f());
        buffer.writeQuaternion(this.orientation);
        buffer.writeByte(this.wings.ordinal());
        buffer.writeByte(this.rings);
    }

    private static PhantomFlightPayload read(FriendlyByteBuf buffer) {
        return new PhantomFlightPayload(buffer.readVarInt(), buffer.readVec3(), new Vec3(buffer.readVector3f()), buffer.readQuaternion(),
                Wings.ALL[Math.floorMod(buffer.readByte(), Wings.ALL.length)], buffer.readUnsignedByte());
    }

    @Override
    public Type<PhantomFlightPayload> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        if (context.player().level().getEntity(this.entity) instanceof ApexPhantom phantom) phantom.apex$pose().receive(this);
    }
}
