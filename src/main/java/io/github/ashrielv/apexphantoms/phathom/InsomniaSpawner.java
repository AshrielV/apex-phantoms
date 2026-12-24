package io.github.ashrielv.apexphantoms.phathom;

import io.github.ashrielv.apexphantoms.Config;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerSpawnPhantomsEvent;
import net.neoforged.neoforge.event.level.ModifyCustomSpawnersEvent;

import javax.annotation.Nullable;

/**
 * Vanilla sends phantoms to the overworld and nowhere else. This sends phathoms along wherever phantoms come, and brings both to the
 * dimensions the config names. Every dimension has one, so a change of the config counts at once.
 */
public final class InsomniaSpawner implements CustomSpawner {
    /** Whether the phantoms of one of these are being decided on right now. */
    private static boolean rolling;

    /** Vanilla's own spawner, or null where phantoms come anyway. */
    @Nullable
    private final PhantomSpawner phantoms;
    private final PhathomSpawner phathoms = new PhathomSpawner();

    private InsomniaSpawner(boolean phantomsCome) {
        this.phantoms = phantomsCome ? null : new PhantomSpawner();
    }

    static void register(IEventBus gameBus) {
        // Last, to see what other mods have added.
        gameBus.addListener(EventPriority.LOWEST, (ModifyCustomSpawnersEvent event) ->
                event.addCustomSpawner(new InsomniaSpawner(event.getCustomSpawners().stream().anyMatch(PhantomSpawner.class::isInstance))));
        gameBus.addListener(EventPriority.LOWEST, InsomniaSpawner::leaveCavesToPhathoms);
    }

    @Override
    public int tick(ServerLevel level, boolean spawnEnemies, boolean spawnFriendlies) {
        int spawned = 0;
        if (this.phantoms != null) {
            if (!Config.insomniaIn(level.dimension())) return 0;
            rolling = true;
            try {
                spawned = this.phantoms.tick(level, spawnEnemies, spawnFriendlies);
            } finally {
                rolling = false;
            }
        }
        return spawned + this.phathoms.tick(level, spawnEnemies, spawnFriendlies);
    }

    /** Where there is no sky, vanilla's phantoms do not mind a roof, and both would come at once. */
    private static void leaveCavesToPhathoms(PlayerSpawnPhantomsEvent event) {
        if (!rolling || event.getResult() != PlayerSpawnPhantomsEvent.Result.DEFAULT || !Config.phathoms()) return;
        if (event.getEntity() instanceof ServerPlayer player && PhathomSpawner.underground(player.serverLevel(), player.blockPosition())) {
            event.setResult(PlayerSpawnPhantomsEvent.Result.DENY);
        }
    }
}
