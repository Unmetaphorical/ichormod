package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.IchorAttachments;
import yellowstack.ichor.Ichorofswiftness;
import yellowstack.ichor.Ichorofgravity;
import yellowstack.ichor.Ichorofvelocity;

public record ConfirmIchorPayload() implements CustomPacketPayload {
    public static final Type<ConfirmIchorPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "confirm_ichor"));

    public static final StreamCodec<FriendlyByteBuf, ConfirmIchorPayload> STREAM_CODEC =
            StreamCodec.unit(new ConfirmIchorPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ConfirmIchorPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED))) {
                player.sendOverlayMessage(Component.literal("Your Ichor is already permanently bound."));
                return;
            }

            ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
            if (!(stack.getItem() instanceof Ichorofswiftness)
                    && !(stack.getItem() instanceof Ichorofgravity)
                    && !(stack.getItem() instanceof Ichorofvelocity)) {
                stack = player.getItemInHand(InteractionHand.OFF_HAND);
            }
            if (!(stack.getItem() instanceof Ichorofswiftness)
                    && !(stack.getItem() instanceof Ichorofgravity)
                    && !(stack.getItem() instanceof Ichorofvelocity)) {
                return;
            }

            ItemStack boundStack = stack.copyWithCount(1);
            stack.shrink(1);

            player.setData(IchorAttachments.ICHOR_ITEM, boundStack);
            player.setData(IchorAttachments.ICHOR_LOCKED, true);
            player.setData(IchorAttachments.ABILITY_ACTIVE, true);
            IchorHudStatePayload.send(player);
            if (boundStack.getItem() instanceof Ichorofswiftness) {
                Ichorofswiftness.applySpeed(player);
            } else if (boundStack.getItem() instanceof Ichorofgravity) {
                GravityStatePayload.send(player, true, -1);
            } else {
                GravityStatePayload.send(player, false, -1);
            }

            player.sendOverlayMessage(
                    Component.literal("Permanently bound " + boundStack.getHoverName().getString() + " — press R to toggle.")
            );
        });
    }
}
