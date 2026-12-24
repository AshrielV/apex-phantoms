package io.github.ashrielv.apexphantoms;

import io.github.ashrielv.apexphantoms.ai.PhantomBrain;
import io.github.ashrielv.apexphantoms.client.PhantomPose;

/** What the mixin adds to every phantom. */
public interface ApexPhantom {
    /** Decides and flies. Server side only. */
    PhantomBrain apex$brain();

    /** What the flight looks like. Client side only. */
    PhantomPose apex$pose();
}
