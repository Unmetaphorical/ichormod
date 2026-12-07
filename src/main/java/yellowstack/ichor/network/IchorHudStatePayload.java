package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.IchorAttachments;
import yellowstack.ichor.Ichorofgravity;

public record IchorHudStatePayload(boolean hasIchor, boolean active, boolean gravityIchor,
                                   boolean velocityIchor, int burstCooldownTicks)
        implements CustomPacketPayload {
    public static final Type<IchorHudStatePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "ichor_hud_state"));

    public static final StreamCodec<FriendlyByteBuf, IchorHudStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public IchorHudStatePayload decode(FriendlyByteBuf buffer) {
            return new IchorHudStatePayload(buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readBoolean(), buffer.readVarInt());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, IchorHudStatePayload payload) {
            buffer.writeBoolean(payload.hasIchor());
            buffer.writeBoolean(payload.active());
            buffer.writeBoolean(payload.gravityIchor());
            buffer.writeBoolean(payload.velocityIchor());
            buffer.writeVarInt(payload.burstCooldownTicks());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player) {
        boolean hasIchor = Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED));
        boolean active = hasIchor && Boolean.TRUE.equals(player.getData(IchorAttachments.ABILITY_ACTIVE));
        boolean gravityIchor = hasIchor
                && player.getData(IchorAttachments.ICHOR_ITEM).getItem() instanceof Ichorofgravity;
        boolean velocityIchor = hasIchor
                && player.getData(IchorAttachments.ICHOR_ITEM).getItem() instanceof yellowstack.ichor.Ichorofvelocity;
        int cooldownTicks = gravityIchor ? Ichorofgravity.getBurstCooldownRemaining(player) : 0;
        PacketDistributor.sendToPlayer(player,
                new IchorHudStatePayload(hasIchor, active, gravityIchor, velocityIchor, cooldownTicks));
    }

    public static void handle(IchorHudStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> yellowstack.ichor.client.ClientInput.setHudIchorState(
                payload.hasIchor(), payload.active(), payload.gravityIchor(), payload.velocityIchor()));
        context.enqueueWork(() -> yellowstack.ichor.client.ClientInput.setHudBurstCooldownTicks(
                payload.burstCooldownTicks()));
    }
}
