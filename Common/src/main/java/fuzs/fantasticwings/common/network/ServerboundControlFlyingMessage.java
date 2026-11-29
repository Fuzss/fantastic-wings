package fuzs.fantasticwings.common.network;

import fuzs.fantasticwings.common.flight.Flight;
import fuzs.fantasticwings.common.init.ModRegistry;
import fuzs.puzzleslib.common.api.network.v4.message.MessageListener;
import fuzs.puzzleslib.common.api.network.v4.message.play.ServerboundPlayMessage;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;

public record ServerboundControlFlyingMessage(Flight.Mode mode) implements ServerboundPlayMessage {
    public static final StreamCodec<ByteBuf, ServerboundControlFlyingMessage> STREAM_CODEC = StreamCodec.composite(
            Flight.Mode.STREAM_CODEC,
            ServerboundControlFlyingMessage::mode,
            ServerboundControlFlyingMessage::new);

    @Override
    public MessageListener<Context> getListener() {
        return new MessageListener<Context>() {
            @Override
            public void accept(Context context) {
                ServerPlayer player = context.player();
                Flight flight = ModRegistry.FLIGHT_ATTACHMENT_TYPE.getOrDefault(player, Flight.VOID);
                if (flight.canFly(player) || ServerboundControlFlyingMessage.this.mode() == Flight.Mode.NONE) {
                    flight = flight.setMode(player, ServerboundControlFlyingMessage.this.mode());
                    ModRegistry.FLIGHT_ATTACHMENT_TYPE.set(player, flight);
                }
            }
        };
    }
}
