package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.Ichorofvelocity;

public record VelocityActionPayload(int action, int targetId) implements CustomPacketPayload {
    public static final int RETURN_OBJECTS = 0;
    public static final int SUPPRESS_PLAYER = 1;
    public static final int SAVE_OBJECTS = 2;
    public static final Type<VelocityActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "velocity_action"));
    public static final StreamCodec<FriendlyByteBuf, VelocityActionPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public VelocityActionPayload decode(FriendlyByteBuf buffer) {
            return new VelocityActionPayload(buffer.readVarInt(), buffer.readVarInt());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, VelocityActionPayload payload) {
            buffer.writeVarInt(payload.action());
            buffer.writeVarInt(payload.targetId());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(VelocityActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && payload.action() >= RETURN_OBJECTS && payload.action() <= SAVE_OBJECTS) {
                Ichorofvelocity.handleAction(player, payload.action(), payload.targetId());
            }
        });
    }
}
