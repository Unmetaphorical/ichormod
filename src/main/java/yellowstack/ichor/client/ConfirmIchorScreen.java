package yellowstack.ichor.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import yellowstack.ichor.network.ConfirmIchorPayload;

public class ConfirmIchorScreen extends Screen {
    private final ItemStack candidateStack;

    public ConfirmIchorScreen(ItemStack candidateStack) {
        super(Component.literal("Confirm Permanent Ichor"));
        this.candidateStack = candidateStack.copyWithCount(1);
    }

    public static void open(ItemStack stack) {
        Minecraft.getInstance().gui.setScreen(new ConfirmIchorScreen(stack));
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int centerY = this.height / 2;

        this.addRenderableWidget(Button.builder(
                Component.literal("Confirm (Permanent)"),
                btn -> {
                    ClientPacketDistributor.sendToServer(new ConfirmIchorPayload());
                    this.onClose();
                }
        ).bounds(centerX - 105, centerY + 20, 100, 20).build());

        this.addRenderableWidget(Button.builder(
                Component.literal("Cancel"),
                btn -> this.onClose()
        ).bounds(centerX + 5, centerY + 20, 100, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int centerX = this.width / 2;
        int centerY = this.height / 2;

        graphics.centeredText(
                this.font,
                Component.literal("Bind " + candidateStack.getHoverName().getString() + " permanently?"),
                centerX,
                centerY - 28,
                0xFFFFFF
        );
        graphics.centeredText(
                this.font,
                Component.literal("This choice cannot be undone and survives death."),
                centerX,
                centerY - 10,
                0xFFAA55
        );
    }
}