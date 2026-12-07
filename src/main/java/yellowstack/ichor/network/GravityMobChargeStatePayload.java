package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;

public record GravityMobChargeStatePayload(boolean charging, int ticks, int duration)
        implements CustomPacketPayload {
    public static final Type<GravityMobChargeStatePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "gravity_mob_charge_state"));
    public static final StreamCodec<FriendlyByteBuf, GravityMobChargeStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GravityMobChargeStatePayload decode(FriendlyByteBuf buffer) {
            return new GravityMobChargeStatePayload(buffer.readBoolean(), buffer.readVarInt(), buffer.readVarInt());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, GravityMobChargeStatePayload payload) {
            buffer.writeBoolean(payload.charging());
            buffer.writeVarInt(payload.ticks());
            buffer.writeVarInt(payload.duration());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, boolean charging, int ticks, int duration) {
        PacketDistributor.sendToPlayer(player, new GravityMobChargeStatePayload(charging, ticks, duration));
    }

    public static void handle(GravityMobChargeStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> yellowstack.ichor.client.ClientInput.setMobChargeState(
                payload.charging(), payload.ticks(), payload.duration()));
    }
}
