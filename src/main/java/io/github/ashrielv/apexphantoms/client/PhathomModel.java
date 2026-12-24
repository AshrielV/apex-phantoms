package io.github.ashrielv.apexphantoms.client;

import io.github.ashrielv.apexphantoms.ApexPhantoms;
import io.github.ashrielv.apexphantoms.phathom.Phathom;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.EnumSet;

/** A phantom whose wings are split lengthwise into four legs. Each leg finds its own way from the shoulder to where the claw is. */
public final class PhathomModel extends HierarchicalModel<Phathom> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApexPhantoms.id("phathom"), "main");

    /** The lengths of a leg's three parts, in pixels: the wing's base, and its tip in two halves. */
    private static final float UPPER = 6, MIDDLE = 6, LOWER = 7;
    private static final float GROUND = 24;
    private static final float CLAW_TILT = 0.1F;
    private static final float BODY_Y = 12;
    private static final float SHOULDER_X = 2, FRONT_Z = -2.75F, BACK_Z = 2.75F;
    private static final String[] LEGS = {"front_left", "front_right", "back_left", "back_right"};

    private record Leg(ModelPart upper, ModelPart middle, ModelPart lower, ModelPart claw, boolean left) {
    }

    private final ModelPart root;
    private final ModelPart body;
    private final ModelPart neckBase;
    private final ModelPart neckTip;
    private final ModelPart head;
    private final ModelPart[] tail;
    private final Leg[] legs = new Leg[LEGS.length];
    private float partialTick;

    public PhathomModel(ModelPart root) {
        this.root = root;
        this.body = root.getChild("body");
        this.neckBase = this.body.getChild("neck_base");
        this.neckTip = this.neckBase.getChild("neck_tip");
        this.head = this.neckTip.getChild("head");
        ModelPart base = this.body.getChild("tail_base"), middle = base.getChild("tail_middle");
        this.tail = new ModelPart[]{base, middle, middle.getChild("tail_tip")};
        for (int i = 0; i < LEGS.length; i++) {
            ModelPart upper = this.body.getChild(LEGS[i]), knee = upper.getChild("middle"), lower = knee.getChild("lower");
            this.legs[i] = new Leg(upper, knee, lower, lower.getChild("claw"), i % 2 == 0);
        }
    }

    public static LayerDefinition layer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition body = mesh.getRoot().addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 8).addBox(-2.5F, -1.5F, -4.5F, 5, 3, 9), PartPose.offset(0, BODY_Y, 0));
        PartDefinition neckBase = body.addOrReplaceChild("neck_base", CubeListBuilder.create().texOffs(24, 0).addBox(-1.5F, -1, -3, 3, 2, 3), PartPose.offset(0, -0.25F, -4));
        PartDefinition neckTip = neckBase.addOrReplaceChild("neck_tip", CubeListBuilder.create().texOffs(36, 0).addBox(-1.5F, -1, -3, 3, 2, 3), PartPose.offset(0, 0, -2.5F));
        // The head keeps the phantom's place on the texture, so the phantom's glowing eyes fit.
        neckTip.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-3.5F, -1.5F, -5, 7, 3, 5), PartPose.offset(0, 0, -2.25F));
        body.addOrReplaceChild("tail_base", CubeListBuilder.create().texOffs(3, 20).addBox(-1.5F, -1, 0, 3, 2, 6), PartPose.offset(0, -0.25F, 4))
                .addOrReplaceChild("tail_middle", CubeListBuilder.create().texOffs(0, 28).addBox(-0.5F, -0.5F, 0, 1, 1, 3), PartPose.offset(0, 0, 5.75F))
                .addOrReplaceChild("tail_tip", CubeListBuilder.create().texOffs(8, 28).addBox(-0.5F, -0.5F, 0, 1, 1, 3), PartPose.offset(0, 0, 2.75F));
        for (int i = 0; i < LEGS.length; i++) {
            boolean left = i % 2 == 0, front = i < 2;
            float side = left ? 1 : -1, z = front ? FRONT_Z : BACK_Z;
            int depth = front ? 4 : 5, v = front ? 6 : 22;
            PartDefinition upper = body.addOrReplaceChild(LEGS[i], limb(left, 28, v, UPPER, 2, depth), PartPose.offset(side * SHOULDER_X, 0, z));
            PartDefinition middle = upper.addOrReplaceChild("middle", limb(left, 28, v + depth + 2, MIDDLE, 1, depth), PartPose.offset(side * UPPER, 0, 0));
            PartDefinition lower = middle.addOrReplaceChild("lower", limb(left, 28, v + depth * 2 + 3, LOWER, 1, depth), PartPose.offset(side * MIDDLE, 0, 0));
            // Flat, and seen from both sides, so one face is enough.
            CubeListBuilder claw = CubeListBuilder.create().texOffs(0, front ? 33 : 38).mirror(!left)
                    .addBox(left ? 0 : -4, 0, -depth / 2F, 4, 0, depth, EnumSet.of(Direction.DOWN));
            lower.addOrReplaceChild("claw", claw, PartPose.offset(side * LOWER, 0, 0));
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static CubeListBuilder limb(boolean left, int u, int v, float length, float height, float depth) {
        return CubeListBuilder.create().texOffs(u, v).mirror(!left).addBox(left ? 0 : -length, -height / 2, -depth / 2, length, height, depth);
    }

    @Override
    public ModelPart root() {
        return this.root;
    }

    @Override
    public void prepareMobModel(Phathom phathom, float limbSwing, float limbSwingAmount, float partialTick) {
        this.partialTick = partialTick;
    }

    @Override
    public void setupAnim(Phathom phathom, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        PhathomPose pose = phathom.pose();
        float breath = Mth.sin(ageInTicks * 0.09F) * 0.35F;
        this.body.y = BODY_Y + pose.sink(this.partialTick) + breath;

        Quaternionf bend = toModel(pose.bend(this.partialTick)), rest = toModel(pose.head(phathom, this.partialTick));
        turn(this.neckBase, bend);
        turn(this.neckTip, bend);
        turn(this.head, new Quaternionf(bend).mul(bend).conjugate().mul(rest));
        float stretch = pose.stretch(this.partialTick);
        this.neckBase.z = -4 - stretch * 0.5F;
        this.neckTip.z = -2.5F - stretch * 0.5F;

        // Up off the ground, curling further towards the tip.
        float pitch = pose.tailPitch(this.partialTick), yaw = pose.tailYaw(this.partialTick);
        for (int i = 0; i < this.tail.length; i++) {
            this.tail[i].xRot = 0.42F + 0.1F * i + pitch * 0.8F + Mth.sin(ageInTicks * 0.09F - i * 0.8F) * 0.05F;
            this.tail[i].yRot = yaw * 0.7F + Mth.sin(ageInTicks * 0.07F - i * 0.9F) * 0.12F;
        }

        Vec3 center = phathom.getPosition(this.partialTick).add(0, phathom.getBbHeight() * 0.5, 0);
        Vector3f up = pose.up(this.partialTick);
        for (int i = 0; i < this.legs.length; i++) this.reach(this.legs[i], pose.foot(i, this.partialTick, center).div(phathom.getScale()), up);
    }

    /**
     * Bends a leg so its claw ends up at {@code foot}. It always drops steeply first and flares outwards last, so a pair of legs
     * makes a peak with hollow sides and never an arch. The claw lies along the ground, which is square to {@code up}.
     */
    private void reach(Leg leg, Vector3f foot, Vector3f up) {
        float side = leg.left ? 1 : -1;
        float x = (-foot.x * 16 - leg.upper.x) * side;
        float y = GROUND - (foot.y + PhathomPose.GROUND) * 16 - this.body.y;
        float z = foot.z * 16 - leg.upper.z;
        float out = Mth.sqrt(x * x + z * z);
        // The outer parts bend by the same angle either way from the middle one, which leaves a quadratic for its cosine.
        float distance = Mth.clamp(Mth.sqrt(out * out + y * y), 5, UPPER + MIDDLE + LOWER - 0.05F);
        float a = 4 * UPPER * LOWER, b = 2 * MIDDLE * (UPPER + LOWER), c = MIDDLE * MIDDLE + (UPPER - LOWER) * (UPPER - LOWER) - distance * distance;
        float bend = (float) Math.acos(Mth.clamp((-b + Mth.sqrt(Math.max(0, b * b - 4 * a * c))) / (2 * a), -1, 1));
        float slope = (float) (Mth.atan2(y, out) - Mth.atan2((UPPER - LOWER) * Mth.sin(bend), MIDDLE + (UPPER + LOWER) * Mth.cos(bend)));

        // Close to the ground the outer part lies flat on it instead of dipping through and coming back up. The other two make up for it.
        float lower = slope - bend;
        if (lower < 0) lower *= 1 - Mth.clamp(y / 5, 0, 1);
        float left = out - LOWER * Mth.cos(lower), drop = y - LOWER * Mth.sin(lower);
        float half = (float) Math.acos(Mth.clamp(Mth.sqrt(left * left + drop * drop) / (UPPER + MIDDLE), 0, 1));
        float line = (float) Mth.atan2(drop, left), upper = line + half, middle = line - half;

        Quaternionf turn = new Quaternionf().rotateY((float) Mth.atan2(-z, x) * side).rotateZ(upper * side);
        turn(leg.upper, turn);
        leg.middle.zRot = (middle - upper) * side;
        leg.lower.zRot = (lower - middle) * side;
        // The tips point down a little, but not so far that they sink in.
        float rise = out < 0.01F ? 0 : (z * up.z - x * side * up.x) / out;
        float claw = Mth.clamp((float) Mth.atan2(rise, Math.max(up.y, 0.2F)), -0.7F, 0.7F) + CLAW_TILT;
        leg.claw.zRot = (claw - lower) * side;
    }

    /** From body space, where up is +Y and right is +X, to the model's, where both are the other way around. */
    private static Quaternionf toModel(Quaternionf q) {
        return new Quaternionf(-q.x, -q.y, q.z, q.w);
    }

    private static void turn(ModelPart part, Quaternionf q) {
        Vector3f angles = q.getEulerAnglesZYX(new Vector3f());
        part.setRotation(angles.x, angles.y, angles.z);
    }
}
