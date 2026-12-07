package yellowstack.ichor.inventory;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import yellowstack.ichor.IchorAttachments;
import yellowstack.ichor.Ichorofswiftness;
import yellowstack.ichor.Ichorofgravity;

public class IchorSlot extends Slot {
    private final Player player;

    public IchorSlot(Player player, Container container, int slot, int x, int y) {
        super(container, slot, x, y);
        this.player = player;
    }

    private boolean isLocked() {
        return Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED));
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        if (isLocked()) {
            return false;
        }
        return stack.getItem() instanceof Ichorofswiftness || stack.getItem() instanceof Ichorofgravity;
    }

    @Override
    public boolean mayPickup(Player player) {
        return !isLocked();
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }
}
