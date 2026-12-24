package io.github.ashrielv.apexphantoms;

import io.github.ashrielv.apexphantoms.flight.PlayerFlight;
import io.github.ashrielv.apexphantoms.network.PhantomFlightPayload;
import io.github.ashrielv.apexphantoms.phathom.PhathomContent;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(ApexPhantoms.ID)
public final class ApexPhantoms {
    public static final String ID = "apex_phantoms";

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> SHRIEK = SOUNDS.register("entity.phantom.shriek", SoundEvent::createVariableRangeEvent);
    /** The warden's sonic boom, but facing along its velocity instead of the camera. The length of the velocity is its scale. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SONIC_RING = PARTICLES.register("sonic_ring", () -> new SimpleParticleType(true));

    public ApexPhantoms(IEventBus modBus, ModContainer container) {
        SOUNDS.register(modBus);
        PARTICLES.register(modBus);
        PhathomContent.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        modBus.addListener((RegisterPayloadHandlersEvent event) ->
                event.registrar("1").playToClient(PhantomFlightPayload.TYPE, PhantomFlightPayload.CODEC, PhantomFlightPayload::handle));
        NeoForge.EVENT_BUS.addListener(PlayerFlight::onLevelTick);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
