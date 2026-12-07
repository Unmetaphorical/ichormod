package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.IchorAttachments;
import yellowstack.ichor.Ichorofswiftness;
import yellowstack.ichor.Ichorofgravity;
import yellowstack.ichor.Ichorofvelocity;

public record ToggleAbilityPayload() implements CustomPacketPayload {
    public static final Type<ToggleAbilityPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "toggle_ability"));

    public static final StreamCodec<FriendlyByteBuf, ToggleAbilityPayload> STREAM_CODEC =
            StreamCodec.unit(new ToggleAbilityPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ToggleAbilityPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED))) {
                player.sendOverlayMessage(Component.literal("You have not permanently bound an Ichor yet."));
                return;
            }

            boolean nextActive = !Boolean.TRUE.equals(player.getData(IchorAttachments.ABILITY_ACTIVE));
            player.setData(IchorAttachments.ABILITY_ACTIVE, nextActive);
            IchorHudStatePayload.send(player);

            if (player.getData(IchorAttachments.ICHOR_ITEM).getItem() instanceof Ichorofswiftness) {
                if (nextActive) {
                    Ichorofswiftness.applySpeed(player);
                    player.sendOverlayMessage(Component.literal("Ichor of Swiftness: ON"));
                } else {
                    Ichorofswiftness.removeSpeed(player);
                    player.sendOverlayMessage(Component.literal("Ichor of Swiftness: OFF"));
                }
                GravityStatePayload.send(player, false, -1);
            } else if (player.getData(IchorAttachments.ICHOR_ITEM).getItem() instanceof Ichorofgravity) {
                if (nextActive) {
                    player.setData(IchorAttachments.GRAVITY_TARGET, -1);
                    GravityStatePayload.send(player, true, -1);
                    player.sendOverlayMessage(Component.literal("Ichor of Gravity: ON"));
                } else {
                    player.setData(IchorAttachments.GRAVITY_TARGET, -1);
                    Ichorofgravity.releaseHeldObject(player, false);
                    GravityStatePayload.send(player, false, -1);
                    player.sendOverlayMessage(Component.literal("Ichor of Gravity: OFF"));
                }
            } else if (player.getData(IchorAttachments.ICHOR_ITEM).getItem() instanceof Ichorofvelocity) {
                if (!nextActive) {
                    Ichorofvelocity.releaseCaughtObjects(player, false);
                }
                GravityStatePayload.send(player, false, -1);
                player.sendOverlayMessage(Component.literal("Ichor of Velocity: " + (nextActive ? "ON" : "OFF")));
            }
        });
    }
}
