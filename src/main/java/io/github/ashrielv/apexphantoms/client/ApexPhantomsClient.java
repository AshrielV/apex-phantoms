package io.github.ashrielv.apexphantoms.client;

import io.github.ashrielv.apexphantoms.ApexPhantoms;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = ApexPhantoms.ID, dist = Dist.CLIENT)
public final class ApexPhantomsClient {
    public ApexPhantomsClient(IEventBus modBus, ModContainer container) {
        modBus.addListener((RegisterParticleProvidersEvent event) -> event.registerSpriteSet(ApexPhantoms.SONIC_RING.get(), SonicRingParticle::provider));
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
