package fuzs.fantasticwings.common.client.renderer.entity.layers;

import com.mojang.blaze3d.vertex.PoseStack;
import fuzs.fantasticwings.common.client.flight.apparatus.WingForm;
import fuzs.fantasticwings.common.client.handler.ClientEventHandler;
import fuzs.fantasticwings.common.client.handler.FlightRenderData;
import fuzs.fantasticwings.common.init.ModTags;
import fuzs.puzzleslib.common.api.client.renderer.v2.RenderStateExtraData;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.EntityType;

public class ModWingsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    public ModWingsLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderLayerParent, EntityRendererProvider.Context context) {
        super(renderLayerParent);
    }

    public static void addLivingEntityRenderLayers(EntityType<?> entityType, LivingEntityRenderer<?, ?, ?> entityRenderer, EntityRendererProvider.Context context) {
        if (entityRenderer instanceof AvatarRenderer<?> playerRenderer) {
            playerRenderer.addLayer(new ModWingsLayer(playerRenderer, context));
        }
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector nodeCollector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
        if (!state.isInvisible && !state.chestEquipment.is(ModTags.Items.WING_OBSTRUCTIONS_ITEM_TAG)) {
            RenderStateExtraData.getOrDefault(state, ClientEventHandler.FLIGHT_RENDER_DATA_KEY, FlightRenderData.VOID)
                    .wingForm()
                    .ifPresent((WingForm.FormRendererState<?> form) -> {
                        poseStack.pushPose();
                        poseStack.translate(0.0, -0.0625, 0.0);
                        if (!state.chestEquipment.isEmpty()) {
                            poseStack.translate(0.0, 0.0, 0.0625);
                        }

                        this.getParentModel().body.translateAndRotate(poseStack);
                        form.submitModel(poseStack, nodeCollector, lightCoords, state.outlineColor);
                        poseStack.popPose();
                    });
        }
    }
}
