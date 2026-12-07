package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.Ichorofgravity;

public record GravityBurstPayload() implements CustomPacketPayload {
    public static final Type<GravityBurstPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "gravity_burst"));
    public static final StreamCodec<FriendlyByteBuf, GravityBurstPayload> STREAM_CODEC =
            StreamCodec.unit(new GravityBurstPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GravityBurstPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                Ichorofgravity.triggerGravityBurst(player);
            }
        });
    }
}
