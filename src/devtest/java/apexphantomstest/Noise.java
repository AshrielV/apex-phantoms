package apexphantomstest;

import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Counts every sound that hostile mobs make in a dimension. */
final class Noise {
    final Map<String, Integer> heard = new TreeMap<>();
    private final Consumer<PlayLevelSoundEvent.AtPosition> listener;

    Noise(Level level) {
        this.listener = event -> {
            if (event.getLevel() == level && event.getSource() == SoundSource.HOSTILE && event.getSound() != null) this.heard.merge(event.getSound().value().getLocation().toString(), 1, Integer::sum);
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, this.listener);
    }

    Map<String, Integer> stop() {
        NeoForge.EVENT_BUS.unregister(this.listener);
        return this.heard;
    }
}
