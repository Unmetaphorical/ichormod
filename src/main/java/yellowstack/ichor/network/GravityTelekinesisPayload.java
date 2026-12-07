package yellowstack.ichor.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.Ichorofgravity;

public record GravityTelekinesisPayload(int entityId, long blockPos, boolean blockTarget, boolean drop) implements CustomPacketPayload {
    public static final Type<GravityTelekinesisPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "gravity_telekinesis"));

    public static final StreamCodec<FriendlyByteBuf, GravityTelekinesisPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GravityTelekinesisPayload decode(FriendlyByteBuf buffer) {
            return new GravityTelekinesisPayload(buffer.readVarInt(), buffer.readLong(), buffer.readBoolean(), buffer.readBoolean());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, GravityTelekinesisPayload payload) {
            buffer.writeVarInt(payload.entityId());
            buffer.writeLong(payload.blockPos());
            buffer.writeBoolean(payload.blockTarget());
            buffer.writeBoolean(payload.drop());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GravityTelekinesisPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                Ichorofgravity.useTelekinesis(
                        player,
                        payload.entityId(),
                        BlockPos.of(payload.blockPos()),
                        payload.blockTarget(),
                        payload.drop()
                );
            }
        });
    }
}
