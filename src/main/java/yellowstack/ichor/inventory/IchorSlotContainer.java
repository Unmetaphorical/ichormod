package yellowstack.ichor.inventory;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import yellowstack.ichor.IchorAttachments;

public class IchorSlotContainer extends SimpleContainer {
    private final Player player;

    public IchorSlotContainer(Player player) {
        super(1);
        this.player = player;
        super.setItem(0, player.getData(IchorAttachments.ICHOR_ITEM).copy());
    }

    private boolean isLocked() {
        return Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED));
    }

    @Override
    public ItemStack getItem(int slot) {
        ItemStack attached = player.getData(IchorAttachments.ICHOR_ITEM);
        if (!ItemStack.matches(super.getItem(0), attached)) {
            super.setItem(0, attached.copy());
        }
        return super.getItem(0);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (isLocked()) {
            return;
        }
        super.setItem(0, stack);
        player.setData(IchorAttachments.ICHOR_ITEM, stack.copy());
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (isLocked()) {
            return ItemStack.EMPTY;
        }
        ItemStack removed = super.removeItem(0, amount);
        player.setData(IchorAttachments.ICHOR_ITEM, super.getItem(0).copy());
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (isLocked()) {
            return ItemStack.EMPTY;
        }
        ItemStack removed = super.removeItemNoUpdate(0);
        player.setData(IchorAttachments.ICHOR_ITEM, ItemStack.EMPTY);
        return removed;
    }

    @Override
    public void setChanged() {
        super.setChanged();
        if (!isLocked()) {
            player.setData(IchorAttachments.ICHOR_ITEM, super.getItem(0).copy());
        }
    }

    @Override
    public void clearContent() {
        if (isLocked()) {
            return;
        }
        super.clearContent();
        player.setData(IchorAttachments.ICHOR_ITEM, ItemStack.EMPTY);
    }
}