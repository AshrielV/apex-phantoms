package io.github.ashrielv.apexphantoms.flight;

/** How a phantom holds its wings: flap size, flap speed and how far they are swept back. */
public enum Wings {
    FLAP(1.0F, 1.0F, 0.0F),
    GLIDE(0.12F, 0.5F, 0.2F),
    CHASE(0.25F, 0.8F, 0.55F),
    TUCK(0.04F, 0.5F, 1.0F),
    CLIMB(1.7F, 1.9F, 0.1F);

    public static final Wings[] ALL = values();

    public final float flapSize;
    public final float flapSpeed;
    public final float sweep;

    Wings(float flapSize, float flapSpeed, float sweep) {
        this.flapSize = flapSize;
        this.flapSpeed = flapSpeed;
        this.sweep = sweep;
    }
}
