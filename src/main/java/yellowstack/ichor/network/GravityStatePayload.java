package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.PacketDistributor;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.client.ClientInput;

public record GravityStatePayload(boolean active, int targetId) implements CustomPacketPayload {
    public static final Type<GravityStatePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "gravity_state"));

    public static final StreamCodec<FriendlyByteBuf, GravityStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GravityStatePayload decode(FriendlyByteBuf buffer) {
            return new GravityStatePayload(buffer.readBoolean(), buffer.readVarInt());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, GravityStatePayload payload) {
            buffer.writeBoolean(payload.active());
            buffer.writeVarInt(payload.targetId());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, boolean active, int targetId) {
        PacketDistributor.sendToPlayer(player, new GravityStatePayload(active, targetId));
    }

    public static void handle(GravityStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientInput.setGravityState(payload.active(), payload.targetId()));
    }
}
