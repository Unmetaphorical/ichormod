package yellowstack.ichor.inventory;

import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import yellowstack.ichor.Ichor;

@EventBusSubscriber(modid = Ichor.MODID)
public final class IchorInventoryHandler {
    public static final int SLOT_X = 77;
    public static final int SLOT_Y = 44;

    private IchorInventoryHandler() {
    }

    public static IchorSlotContainer createContainer(Player player) {
        return new IchorSlotContainer(player);
    }

    public static IchorSlot createSlot(Player player, IchorSlotContainer container) {
        return new IchorSlot(player, container, 0, SLOT_X, SLOT_Y);
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
    }

    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
    }
}