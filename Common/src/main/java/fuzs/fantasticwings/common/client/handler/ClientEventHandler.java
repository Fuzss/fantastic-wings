package fuzs.fantasticwings.common.client.handler;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import fuzs.fantasticwings.common.FantasticWings;
import fuzs.fantasticwings.common.client.audio.WingsOnPlayerSoundInstance;
import fuzs.fantasticwings.common.client.flight.FlightView;
import fuzs.fantasticwings.common.client.flight.apparatus.WingForm;
import fuzs.fantasticwings.common.client.init.ClientModRegistry;
import fuzs.fantasticwings.common.flight.Flight;
import fuzs.fantasticwings.common.init.ModRegistry;
import fuzs.fantasticwings.common.util.MathHelper;
import fuzs.puzzleslib.common.api.client.renderer.v2.RenderStateExtraData;
import fuzs.puzzleslib.common.api.event.v1.core.EventResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Optional;

public class ClientEventHandler {
    public static final ContextKey<FlightRenderData> FLIGHT_RENDER_DATA_KEY = new ContextKey<>(FantasticWings.id(
            "flight_render_data"));

    public static void setupPlayerAnim(AvatarRenderState renderState, HumanoidModel<AvatarRenderState> model) {
        FlightRenderData renderData = RenderStateExtraData.getOrDefault(renderState,
                FLIGHT_RENDER_DATA_KEY,
                FlightRenderData.VOID);
        float flyingAmount = renderData.flyingAmount();
        if (flyingAmount != 0.0F) {
            float hoverPoseWeight = renderData.hoverPoseWeight();
            FlyingPose pose = FlyingPose.lerp(FlyingPose.FLIGHT, FlyingPose.HOVER, hoverPoseWeight);
            float headWeight = flyingAmount * (1.0F - hoverPoseWeight);
            if (headWeight != 0.0F) {
                model.head.xRot = MathHelper.toRadians(MathHelper.lerp(renderState.xRot,
                        renderState.xRot / 4.0F + FlyingPose.FLYING_HEAD_OFFSET,
                        headWeight));
            }

            float armWeight = flyingAmount * (1.0F - hoverPoseWeight);
            if (armWeight != 0.0F) {
                model.leftArm.xRot = MathHelper.lerp(model.leftArm.xRot, FlyingPose.FLYING_ARM_ROTATION, armWeight);
                model.rightArm.xRot = MathHelper.lerp(model.rightArm.xRot, FlyingPose.FLYING_ARM_ROTATION, armWeight);
            }

            model.leftLeg.xRot = MathHelper.lerp(model.leftLeg.xRot, pose.leg(), flyingAmount);
            model.rightLeg.xRot = MathHelper.lerp(model.rightLeg.xRot, pose.leg(), flyingAmount);
        }
    }

    public static void setupPlayerRotations(AvatarRenderState renderState, PoseStack poseStack) {
        FlightRenderData renderData = RenderStateExtraData.getOrDefault(renderState,
                FLIGHT_RENDER_DATA_KEY,
                FlightRenderData.VOID);
        float flyingAmount = renderData.flyingAmount();
        if (flyingAmount > 0.0F) {
            FlyingPose pose = FlyingPose.lerp(FlyingPose.FLIGHT, FlyingPose.HOVER, renderData.hoverPoseWeight());
            poseStack.rotate(Axis.ZP.rotationDegrees(MathHelper.lerpDegrees(0.0F,
                    pose.roll() * renderData.roll(),
                    flyingAmount)));
            poseStack.rotate(Axis.XP.rotationDegrees(MathHelper.lerpDegrees(0.0F,
                    pose.pitch() * renderData.pitch(),
                    flyingAmount)));
            poseStack.translate(0.0, -pose.drop() * MathHelper.easeInOut(flyingAmount), 0.0);
        }
    }

    public static EventResult onEntityLoad(Entity entity, ClientLevel level) {
        if (entity instanceof LocalPlayer player) {
            Minecraft.getInstance().getSoundManager().play(new WingsOnPlayerSoundInstance(player));
        }

        return EventResult.PASS;
    }

    public static void onExtractEntityRenderState(Entity entity, EntityRenderState entityRenderState, float partialTick) {
        if (entity instanceof AbstractClientPlayer player && entityRenderState instanceof AvatarRenderState state) {
            FlightView flightView = ClientModRegistry.FLIGHT_VIEW_ATTACHMENT_TYPE.getOrDefault(entity, FlightView.VOID);
            Flight flight = ModRegistry.FLIGHT_ATTACHMENT_TYPE.getOrDefault(player, Flight.VOID);
            float roll = MathHelper.lerpDegrees(player.yBodyRotO - player.yRotO,
                    player.yBodyRot - player.getYRot(),
                    partialTick);
            float pitch = -MathHelper.lerpDegrees(player.xRotO, player.getXRot(), partialTick) - 90.0F;
            float flyingAmount = flight.getFlyingAmount(partialTick);
            float hoverPoseWeight = flightView.getHoverPoseWeight(partialTick);
            // Keep vanilla limb animation on hover (attacks, item use) but not movement-driven swing.
            state.walkAnimationSpeed *= 1.0F - flyingAmount * hoverPoseWeight;
            Optional<WingForm.FormRendererState<?>> wingForm = flightView.getFormRenderer()
                    .map((WingForm.FormRenderer<?> form) -> form.pack(partialTick));
            RenderStateExtraData.set(entityRenderState,
                    FLIGHT_RENDER_DATA_KEY,
                    new FlightRenderData(wingForm, flyingAmount, roll, pitch, hoverPoseWeight));
            if (mustPreventCrouchingOffset(player)) {
                state.isCrouching = false;
            }

            if (flight.wings().isPresent()) {
                state.showCape = false;
            }
        }
    }

    private static boolean mustPreventCrouchingOffset(Player player) {
        if (player.isCrouching()) {
            Flight flight = ModRegistry.FLIGHT_ATTACHMENT_TYPE.getOrDefault(player, Flight.VOID);
            // crouching increases falling speed when not flying but having wings,
            // treat this just like creative mode descending where the player model is not offset for crouching
            return flight.isFlying() || flight.isHovering()
                    || !flight.isEmpty() && player.getDeltaMovement().y() < -0.5;
        }

        return false;
    }

    public static EventResult onSubmitArmWithItem(FirstPersonHandsAndItemsRenderer handsAndItemsRenderer, PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTicks, float xRot, InteractionHand hand, float attack, ItemStack itemStack, float inverseArmHeight, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, int lightCoords) {
        if (hand == InteractionHand.OFF_HAND && playerState.avatarRenderState != null && itemStack.isEmpty()
                && !state.isScoping && !playerState.avatarRenderState.isInvisible
                && !state.mainHandItem.is(Items.FILLED_MAP)) {
            Player player = Minecraft.getInstance().player;
            if (player != null && ModRegistry.FLIGHT_ATTACHMENT_TYPE.getOrDefault(player, Flight.VOID).isFlying()) {
                handsAndItemsRenderer.submitPlayerArm(poseStack,
                        submitNodeCollector,
                        lightCoords,
                        inverseArmHeight,
                        attack,
                        hand,
                        playerState.avatarRenderState.mainArm.getOpposite(),
                        playerState);
                return EventResult.INTERRUPT;
            }
        }

        return EventResult.PASS;
    }

    public static void onTurn(Entity entity, float deltaYaw) {
        if (entity instanceof Player player && ModRegistry.FLIGHT_ATTACHMENT_TYPE.getOrDefault(player, Flight.VOID)
                .isFlying()) {
            float theta = Mth.wrapDegrees(player.getYRot() - player.yBodyRot);
            if (theta < -50.0F || theta > 50.0F) {
                player.yBodyRot += deltaYaw;
                player.yBodyRotO += deltaYaw;
            }
        }
    }

    private record FlyingPose(float leg, float roll, float pitch, double drop) {
        private static final float FLYING_ARM_ROTATION = -3.2F;
        private static final float FLYING_HEAD_OFFSET = -90.0F;
        private static final FlyingPose FLIGHT = new FlyingPose(0.0F, 1.0F, 1.0F, 1.2D);
        private static final FlyingPose HOVER = new FlyingPose(0.2F, 0.0F, 0.0F, 0.0D);

        public static FlyingPose lerp(FlyingPose from, FlyingPose to, float amount) {
            return new FlyingPose(MathHelper.lerp(from.leg, to.leg, amount),
                    MathHelper.lerp(from.roll, to.roll, amount),
                    MathHelper.lerp(from.pitch, to.pitch, amount),
                    Mth.lerp(amount, from.drop, to.drop));
        }
    }
}
