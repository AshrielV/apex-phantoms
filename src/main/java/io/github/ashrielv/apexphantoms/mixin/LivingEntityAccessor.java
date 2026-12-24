package io.github.ashrielv.apexphantoms.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How hard the last hit was. For a moment afterwards, only harder ones get through. */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
    @Accessor("lastHurt")
    float apex$lastHurt();

    @Accessor("lastHurt")
    void apex$setLastHurt(float amount);
}
