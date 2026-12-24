package io.github.ashrielv.apexphantoms.phathom;

import io.github.ashrielv.apexphantoms.ApexPhantoms;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.event.level.ModifyCustomSpawnersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Everything the phathom adds to the game. */
public final class PhathomContent {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApexPhantoms.ID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, ApexPhantoms.ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApexPhantoms.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApexPhantoms.ID);

    public static final DeferredHolder<EntityType<?>, EntityType<Phathom>> PHATHOM = ENTITIES.register("phathom", () -> EntityType.Builder.of(Phathom::new, MobCategory.MONSTER)
            .sized(0.9F, 0.9F).eyeHeight(0.6F).clientTrackingRange(8).updateInterval(1).build(ApexPhantoms.ID + ":phathom"));
    public static final DeferredHolder<MobEffect, MobEffect> WOOZY = EFFECTS.register("woozy", WoozyEffect::new);
    public static final DeferredHolder<SoundEvent, SoundEvent> SHRIEK_SOUND = SOUNDS.register("entity.phathom.shriek", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> HURT_SOUND = SOUNDS.register("entity.phathom.hurt", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> DEATH_SOUND = SOUNDS.register("entity.phathom.death", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> LEAP_SOUND = SOUNDS.register("entity.phathom.leap", SoundEvent::createVariableRangeEvent);
    private static final DeferredItem<Item> SPAWN_EGG = ITEMS.register("phathom_spawn_egg", () -> new DeferredSpawnEggItem(PHATHOM, 0xB5A993, 0x43518A, new Item.Properties()));

    private PhathomContent() {
    }

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        EFFECTS.register(modBus);
        SOUNDS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(PHATHOM.get(), Phathom.attributes().build()));
        modBus.addListener((RegisterSpawnPlacementsEvent event) -> event.register(PHATHOM.get(), SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules, RegisterSpawnPlacementsEvent.Operation.REPLACE));
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) event.accept(SPAWN_EGG);
        });
        // Wherever phantoms come for the sleepless, phathoms do.
        NeoForge.EVENT_BUS.addListener((ModifyCustomSpawnersEvent event) -> {
            if (event.getCustomSpawners().stream().anyMatch(PhantomSpawner.class::isInstance)) event.addCustomSpawner(new PhathomSpawner());
        });
    }
}
