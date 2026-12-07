package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;

public record GravityHoldStatePayload(boolean holding, boolean holdingMob, double distance) implements CustomPacketPayload {
    public static final Type<GravityHoldStatePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "gravity_hold_state"));
    public static final StreamCodec<FriendlyByteBuf, GravityHoldStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GravityHoldStatePayload decode(FriendlyByteBuf buffer) {
            return new GravityHoldStatePayload(buffer.readBoolean(), buffer.readBoolean(), buffer.readDouble());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, GravityHoldStatePayload payload) {
            buffer.writeBoolean(payload.holding());
            buffer.writeBoolean(payload.holdingMob());
            buffer.writeDouble(payload.distance());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, boolean holding, boolean holdingMob, double distance) {
        PacketDistributor.sendToPlayer(player, new GravityHoldStatePayload(holding, holdingMob, distance));
    }

    public static void handle(GravityHoldStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> yellowstack.ichor.client.ClientInput.setTelekinesisHoldState(
                payload.holding(), payload.holdingMob(), payload.distance()));
    }
}
