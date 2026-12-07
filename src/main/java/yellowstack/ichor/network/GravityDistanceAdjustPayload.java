package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.Ichorofgravity;

public record GravityDistanceAdjustPayload(int steps) implements CustomPacketPayload {
    public static final Type<GravityDistanceAdjustPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "gravity_distance_adjust"));
    public static final StreamCodec<FriendlyByteBuf, GravityDistanceAdjustPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public GravityDistanceAdjustPayload decode(FriendlyByteBuf buffer) {
                    return new GravityDistanceAdjustPayload(buffer.readVarInt());
                }

                @Override
                public void encode(FriendlyByteBuf buffer, GravityDistanceAdjustPayload payload) {
                    buffer.writeVarInt(payload.steps());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GravityDistanceAdjustPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                Ichorofgravity.adjustTelekinesisDistance(player, payload.steps());
            }
        });
    }
}
