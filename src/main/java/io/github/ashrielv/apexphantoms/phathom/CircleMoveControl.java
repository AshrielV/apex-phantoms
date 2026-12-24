package io.github.ashrielv.apexphantoms.phathom;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;

/** Vanilla strafing, at a speed of its own choice. */
final class CircleMoveControl extends MoveControl {
    CircleMoveControl(Mob mob) {
        super(mob);
    }

    void circle(float forward, float right, double speed) {
        this.strafe(forward, right);
        this.speedModifier = speed;
    }
}
