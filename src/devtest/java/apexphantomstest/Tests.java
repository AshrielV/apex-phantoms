package apexphantomstest;

import io.github.ashrielv.apexphantoms.ai.PhantomBrain.State;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

@Mod("apex_phantoms_devtest")
public final class Tests {
    static final Logger LOG = LoggerFactory.getLogger("apex_phantoms_devtest");

    static long entries(List<Range.Sample> log, State state) {
        long count = 0;
        for (int i = 1; i < log.size(); i++) if (log.get(i).state() == state && log.get(i - 1).state() != state) count++;
        return count;
    }

    /** Attacks that got within reach. */
    static long hits(List<Range.Sample> log) {
        long count = 0;
        for (int i = 3; i < log.size(); i++) {
            if (log.get(i).state() == State.BREAK_AWAY && log.get(i - 1).state() != State.BREAK_AWAY
                    && log.subList(i - 3, i + 1).stream().anyMatch(s -> s.distance() < 2.5)) count++;
        }
        return count;
    }
}
