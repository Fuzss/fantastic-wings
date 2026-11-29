package fuzs.fantasticwings.common.config;

import fuzs.fantasticwings.common.flight.Flight;
import fuzs.puzzleslib.common.api.config.v3.Config;
import fuzs.puzzleslib.common.api.config.v3.ConfigCore;

public class ServerConfig implements ConfigCore {
    @Config(description = "Allow using wings for flight.")
    public boolean allowFlight = true;
    @Config(description = "Allow using wings for hovering.")
    public boolean allowHover = true;

    public boolean isModeAllowed(Flight.Mode mode) {
        return switch (mode) {
            case FLYING -> this.allowFlight;
            case HOVERING -> this.allowHover;
            case NONE -> true;
        };
    }
}
