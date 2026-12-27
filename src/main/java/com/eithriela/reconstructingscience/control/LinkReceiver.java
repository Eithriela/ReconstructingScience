package com.eithriela.reconstructingscience.control;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import dev.propulsionteam.propulsionsimulated.utility.redstone_link.ShipScopedLinks;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/**
 * Receives a signal from Create's Redstone Links: every transmitter on the frequency within the links' range counts,
 * measured between where the ships really are.
 * <p>
 * It asks the network each time instead of joining it. A Redstone Link that has joined only hears about changes, so
 * one on a ship that flies out of range keeps the last signal. A ship must not keep flying on a signal it lost.
 */
public record LinkReceiver(BlockPos getLocation, Couple<Frequency> getNetworkKey) implements IRedstoneLinkable {
    /**
     * The signal at a position, 0 to 15.
     *
     * @param first  item in the first frequency slot
     * @param second item in the second frequency slot; with both empty there is no signal, unlike on a Redstone Link,
     *               or every link without a frequency would be on this one
     */
    public static int read(ServerLevel level, BlockPos pos, ItemStack first, ItemStack second) {
        if (first.isEmpty() && second.isEmpty()) return 0;
        LinkReceiver receiver = new LinkReceiver(pos, Couple.create(Frequency.of(first), Frequency.of(second)));
        Set<IRedstoneLinkable> network =
                Create.REDSTONE_LINK_NETWORK_HANDLER.networksIn(level).get(receiver.getNetworkKey());
        // Create Propulsion's helper, because its computer API can limit a transmitter to its own ship.
        return network == null ? 0 : ShipScopedLinks.powerAt(level, network, receiver, link -> false);
    }

    @Override
    public int getTransmittedStrength() {
        return 0;
    }

    @Override
    public void setReceivedStrength(int power) {
    }

    @Override
    public boolean isListening() {
        return true;
    }

    @Override
    public boolean isAlive() {
        return true;
    }
}
