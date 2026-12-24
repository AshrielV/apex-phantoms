package io.github.ashrielv.apexphantoms.phathom;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/** Gives the camera weight and drag. The client does the work, see {@code Woozy}. */
final class WoozyEffect extends MobEffect {
    WoozyEffect() {
        super(MobEffectCategory.HARMFUL, 0x43518A);
    }
}
