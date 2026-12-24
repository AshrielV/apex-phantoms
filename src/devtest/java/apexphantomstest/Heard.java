package apexphantomstest;

import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Map;
import java.util.TreeMap;

/** Counts every sound of a hostile mob that the client plays, wherever it comes from. */
final class Heard {
    private static final Map<String, Integer> SOUNDS = new TreeMap<>();

    private Heard() {
    }

    static void listen() {
        NeoForge.EVENT_BUS.addListener((PlaySoundEvent event) -> {
            if (event.getOriginalSound().getSource() == SoundSource.HOSTILE) SOUNDS.merge(event.getOriginalSound().getLocation().toString(), 1, Integer::sum);
        });
    }

    static void report() {
        Tests.LOG.info("CLIENT HEARD {}", SOUNDS);
    }
}
