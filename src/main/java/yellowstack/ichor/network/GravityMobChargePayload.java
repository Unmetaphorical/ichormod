package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.Ichorofgravity;

public record GravityMobChargePayload(boolean charging, boolean cancel) implements CustomPacketPayload {
    public static final Type<GravityMobChargePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "gravity_mob_charge"));
    public static final StreamCodec<FriendlyByteBuf, GravityMobChargePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GravityMobChargePayload decode(FriendlyByteBuf buffer) {
            return new GravityMobChargePayload(buffer.readBoolean(), buffer.readBoolean());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, GravityMobChargePayload payload) {
            buffer.writeBoolean(payload.charging());
            buffer.writeBoolean(payload.cancel());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GravityMobChargePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                Ichorofgravity.setMobCharge(player, payload.charging(), payload.cancel());
            }
        });
    }
}
