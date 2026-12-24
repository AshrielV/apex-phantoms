package io.github.ashrielv.apexphantoms.client;

import io.github.ashrielv.apexphantoms.ApexPhantoms;
import io.github.ashrielv.apexphantoms.phathom.PhathomContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = ApexPhantoms.ID, dist = Dist.CLIENT)
public final class ApexPhantomsClient {
    public ApexPhantomsClient(IEventBus modBus, ModContainer container) {
        modBus.addListener((RegisterParticleProvidersEvent event) -> event.registerSpriteSet(ApexPhantoms.SONIC_RING.get(), SonicRingParticle::provider));
        modBus.addListener((EntityRenderersEvent.RegisterLayerDefinitions event) -> event.registerLayerDefinition(PhathomModel.LAYER, PhathomModel::layer));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> event.registerEntityRenderer(PhathomContent.PHATHOM.get(), PhathomRenderer::new));
        // All there is to see of a shriek are its rings.
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> event.registerEntityRenderer(PhathomContent.SHRIEK.get(), NoopRenderer::new));
        NeoForge.EVENT_BUS.addListener(ApexPhantomsClient::sway);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    /** Woozy players get the cinematic camera. Their own setting stays as it is. */
    private static void sway(CalculatePlayerTurnEvent event) {
        var player = Minecraft.getInstance().player;
        if (player != null && player.hasEffect(PhathomContent.WOOZY)) event.setCinematicCameraEnabled(true);
    }
}
