package io.github.ashrielv.apexphantoms.ai;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;

/** Leaves all movement to the flight model. */
public final class IdleMoveControl extends MoveControl {
    public IdleMoveControl(Mob mob) {
        super(mob);
    }

    @Override
    public void tick() {
    }
}
