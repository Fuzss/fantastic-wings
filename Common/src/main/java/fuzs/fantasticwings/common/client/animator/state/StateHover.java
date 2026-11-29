package fuzs.fantasticwings.common.client.animator.state;

import fuzs.fantasticwings.common.client.animator.Animator;
import fuzs.fantasticwings.common.flight.Flight;
import net.minecraft.world.entity.player.Player;

public final class StateHover extends State {

    public StateHover() {
        super(Animator::beginHover);
    }

    @Override
    protected State createHover() {
        return this;
    }

    @Override
    protected State getDescent(Flight flight, Player player) {
        return this.createIdle();
    }
}
