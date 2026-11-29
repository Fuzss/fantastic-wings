package fuzs.fantasticwings.common.flight;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import fuzs.fantasticwings.common.FantasticWings;
import fuzs.fantasticwings.common.config.ServerConfig;
import fuzs.fantasticwings.common.flight.apparatus.FlightApparatus;
import fuzs.fantasticwings.common.init.ModTags;
import fuzs.fantasticwings.common.network.ServerboundControlFlyingMessage;
import fuzs.fantasticwings.common.util.CubicBezier;
import fuzs.fantasticwings.common.util.MathHelper;
import fuzs.puzzleslib.common.api.network.v4.MessageSender;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntFunction;

public record Flight(Optional<Holder<FlightApparatus>> wings,
                     Mode mode,
                     int timeFlying,
                     int prevTimeFlying,
                     float hoverMotionY) {
    public static final Codec<Flight> CODEC = RecordCodecBuilder.create(instance -> instance.group(FlightApparatus.CODEC.optionalFieldOf(
                            "wing_type").forGetter(Flight::wings),
                    Mode.CODEC.optionalFieldOf("mode", Mode.NONE).forGetter(Flight::mode),
                    Codec.INT.optionalFieldOf("time_flying", 0).forGetter(Flight::timeFlying),
                    Codec.FLOAT.optionalFieldOf("hover_motion_y", 0.0F).forGetter(Flight::hoverMotionY))
            .apply(instance, Flight::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Flight> STREAM_CODEC = StreamCodec.composite(
            FlightApparatus.STREAM_CODEC.apply(ByteBufCodecs::optional),
            Flight::wings,
            Mode.STREAM_CODEC,
            Flight::mode,
            ByteBufCodecs.INT,
            Flight::timeFlying,
            ByteBufCodecs.FLOAT,
            Flight::hoverMotionY,
            Flight::new);
    public static final Flight VOID = new Flight(Optional.empty(), Mode.NONE, 0, 0.0F);
    private static final CubicBezier FLY_AMOUNT_CURVE = new CubicBezier(0.37F, 0.13F, 0.3F, 1.12F);
    private static final int MAX_TIME_FLYING = 20;
    private static final float MIN_SPEED = 0.03F;
    private static final float MAX_SPEED = 0.0715F;
    private static final float Y_BOOST = 0.05F;
    private static final float MANUAL_Y_BOOST = 0.06F;
    private static final float FALL_REDUCTION = 0.9F;
    private static final float PITCH_OFFSET = 30.0F;
    private static final float HOVER_SPEED = 0.015F;
    private static final float HOVER_Y_BOOST = 0.15F;
    private static final float HOVER_Y_REDUCTION = 0.6F;
    private static final float FLIGHT_JUMP_FACTOR = 0.5F;
    private static final float HOVER_JUMP_FACTOR = 0.75F;

    public Flight(Optional<Holder<FlightApparatus>> wings, Mode mode, int timeFlying, float hoverMotionY) {
        this(wings, mode, timeFlying, timeFlying, hoverMotionY);
    }

    /**
     * @see net.minecraft.client.player.LocalPlayer#aiStep
     */
    public Flight setMode(Player player, Mode mode) {
        if (this.mode != mode) {
            float impulse = 0.0F;
            if (mode != Mode.NONE) {
                player.unRide();
                if (player.onGround()) {
                    impulse = player.getJumpPower(1.0F) * (mode == Mode.HOVERING ? HOVER_JUMP_FACTOR :
                            FLIGHT_JUMP_FACTOR);
                    if (player.level().isClientSide()) {
                        player.jumpFromGround();
                        player.setDeltaMovement(player.getDeltaMovement().with(Direction.Axis.Y, impulse));
                    }
                }
            }

            Mutable mutable = this.mutable();
            mutable.mode = mode;
            mutable.hoverMotionY = mode == Mode.HOVERING ? impulse : 0.0F;
            return mutable.immutable();
        } else {
            return this;
        }
    }

    public boolean isFlying() {
        return this.mode == Mode.FLYING;
    }

    public boolean isHovering() {
        return this.mode == Mode.HOVERING;
    }

    public Flight setWings(@Nullable Holder<FlightApparatus> wings) {
        if (wings == null && this.wings.isPresent() || wings != null && !this.is(wings)) {
            Mutable mutable = this.mutable();
            mutable.wings = Optional.ofNullable(wings);
            return mutable.immutable();
        } else {
            return this;
        }
    }

    public boolean isEmpty() {
        return this.wings.isEmpty();
    }

    public boolean is(Holder<FlightApparatus> flightApparatus) {
        Objects.requireNonNull(flightApparatus, "flight apparatus is null");
        return this.wings.filter((Holder<FlightApparatus> holder) -> holder.is(flightApparatus)).isPresent();
    }

    public float getFlyingAmount(float partialTick) {
        return FLY_AMOUNT_CURVE.eval(
                MathHelper.lerp(this.prevTimeFlying, this.timeFlying, partialTick) / MAX_TIME_FLYING);
    }

    public boolean canUseWings(Player player) {
        return !player.getAbilities().flying && !player.getItemBySlot(EquipmentSlot.CHEST)
                .is(ModTags.Items.WING_OBSTRUCTIONS_ITEM_TAG);
    }

    public boolean canFly(Player player) {
        return this.canUseWings(player) && this.wings.filter((Holder<FlightApparatus> holder) -> holder.value()
                .isUsableForFlying(player)).isPresent();
    }

    public boolean canSlowlyDescend(Player player) {
        return this.canUseWings(player) && this.wings.filter((Holder<FlightApparatus> holder) -> holder.value()
                .isUsableForSlowlyDescending(player)).isPresent() && (this.isFlying() || !player.isDescending());
    }

    public static Flight tick(Flight flight, Player player) {
        Mutable mutable = flight.mutable();
        flight.tick(mutable, player);
        flight = mutable.immutable();
        if (player.isEffectiveAi()) {
            flight.onWornUpdate(mutable, player);
        }

        return mutable.immutable();
    }

    private void tick(Mutable flight, Player player) {
        if (flight.mode != Mode.NONE && player.isEffectiveAi() && (!this.canFly(player) || !isModeAllowed(player,
                flight.mode))) {
            flight.mode = Mode.NONE;
        }

        flight.prevTimeFlying = flight.timeFlying;
        if (flight.mode != Mode.NONE) {
            if (flight.timeFlying < MAX_TIME_FLYING) {
                flight.timeFlying++;
            } else if (player.isLocalPlayer() && player.onGround()) {
                flight.mode = Mode.NONE;
                MessageSender.broadcast(new ServerboundControlFlyingMessage(Mode.NONE));
            }
        } else if (flight.timeFlying > 0) {
            flight.timeFlying--;
        }
    }

    /**
     * @see Player#travel(Vec3)
     */
    private void onWornUpdate(Mutable flight, Player player) {
        if (this.isHovering()) {
            player.moveRelative(HOVER_SPEED, new Vec3(player.xxa, 0.0D, player.zza));
            float thrust = isJumping(player) ? HOVER_Y_BOOST : player.isDescending() ? -HOVER_Y_BOOST : 0.0F;
            double velocity = flight.hoverMotionY + thrust;
            flight.hoverMotionY = (float) (HOVER_Y_REDUCTION * velocity);
            player.setDeltaMovement(player.getDeltaMovement().with(Direction.Axis.Y, velocity));
            player.fallDistance = 0.0F;
            return;
        }

        if (this.isFlying()) {
            float speed = Mth.clampedLerp(player.zza, MIN_SPEED, MAX_SPEED);
            float elevationBoost = MathHelper.transform(Math.abs(player.getXRot()), 45.0F, 90.0F, 1.0F, 0.0F);
            float pitch = -MathHelper.toRadians(player.getXRot() - PITCH_OFFSET * elevationBoost);
            float yaw = -MathHelper.toRadians(player.getYRot()) - MathHelper.PI;
            float vxz = -Mth.cos(pitch);
            float vy = Mth.sin(pitch);
            float vz = Mth.cos(yaw);
            float vx = Mth.sin(yaw);
            player.setDeltaMovement(player.getDeltaMovement()
                    .add(vx * vxz * speed,
                            vy * speed + Y_BOOST * (player.getXRot() > 0.0F ? elevationBoost : 1.0D),
                            vz * vxz * speed));
            // similar to swimming where jumping and sneaking help with ascending / descending
            if (player.jumping) {
                // with the elevation boost this can get quite crazy, so don't add as much as when descending
                player.setDeltaMovement(player.getDeltaMovement().add(0.0, MANUAL_Y_BOOST / 2.0F, 0.0));
            } else if (player.isDescending()) {
                player.setDeltaMovement(player.getDeltaMovement().add(0.0, -MANUAL_Y_BOOST, 0.0));
            }
        }

        if (this.canSlowlyDescend(player)) {
            Vec3 deltaMovement = player.getDeltaMovement();
            if (deltaMovement.y() < 0.0D) {
                player.setDeltaMovement(deltaMovement.multiply(1.0D, FALL_REDUCTION, 1.0D));
            }

            player.fallDistance = 0.0F;
        }
    }

    private static boolean isJumping(Player player) {
        return player instanceof ServerPlayer serverPlayer ? serverPlayer.getLastClientInput().jump() : player.jumping;
    }

    private static boolean isModeAllowed(Player player, Mode mode) {
        return player.level().isClientSide() || FantasticWings.CONFIG.get(ServerConfig.class).isModeAllowed(mode);
    }

    public void onFlown(Player player, Vec3 direction) {
        this.wings.ifPresent((Holder<FlightApparatus> holder) -> {
            if (this.isFlying()) {
                holder.value().onFlying(player, direction);
            } else if (this.canSlowlyDescend(player) && player.getDeltaMovement().y() < -0.5) {
                holder.value().onSlowlyDescending(player, direction);
            }
        });
    }

    private Mutable mutable() {
        return new Mutable(this);
    }

    private static class Mutable {
        public Optional<Holder<FlightApparatus>> wings;
        public Mode mode;
        public int timeFlying;
        public int prevTimeFlying;
        public float hoverMotionY;

        public Mutable(Flight flight) {
            this.wings = flight.wings();
            this.mode = flight.mode();
            this.timeFlying = flight.timeFlying();
            this.prevTimeFlying = flight.prevTimeFlying();
            this.hoverMotionY = flight.hoverMotionY();
        }

        public Flight immutable() {
            return new Flight(this.wings, this.mode, this.timeFlying, this.prevTimeFlying, this.hoverMotionY);
        }
    }

    public enum Mode implements StringRepresentable {
        NONE(null),
        FLYING("flight_disabled"),
        HOVERING("hovering_disabled");

        public static final StringRepresentableCodec<Mode> CODEC = StringRepresentable.fromEnum(Mode::values);
        public static final IntFunction<Mode> BY_ID = ByIdMap.continuous(Enum::ordinal,
                values(),
                ByIdMap.OutOfBoundsStrategy.ZERO);
        public static final StreamCodec<ByteBuf, Mode> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, Enum::ordinal);

        public final Component overlayComponent;

        Mode(@Nullable String baseName) {
            this.overlayComponent = baseName != null ?
                    Component.translatable(FantasticWings.id(baseName).toLanguageKey("input"))
                            .withStyle(ChatFormatting.RED) : CommonComponents.EMPTY;
        }

        @Override
        public String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }
}
