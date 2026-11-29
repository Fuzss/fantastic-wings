package fuzs.fantasticwings.common.client.handler;

import fuzs.fantasticwings.common.client.flight.apparatus.WingForm;

import java.util.Optional;

public record FlightRenderData(Optional<WingForm.FormRendererState<?>> wingForm,
                               float flyingAmount,
                               float roll,
                               float pitch,
                               float hoverPoseWeight) {
    public static final FlightRenderData VOID = new FlightRenderData(Optional.empty(), 0.0F, 0.0F, 0.0F, 0.0F);
}
