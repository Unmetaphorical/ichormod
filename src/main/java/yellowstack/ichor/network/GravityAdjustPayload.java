package yellowstack.ichor.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.IchorAttachments;
import yellowstack.ichor.Ichorofgravity;
import yellowstack.ichor.IchorAbilityExperience;

public record GravityAdjustPayload(int targetId, int steps) implements CustomPacketPayload {
    public static final Type<GravityAdjustPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Ichor.MODID, "gravity_adjust"));

    public static final StreamCodec<FriendlyByteBuf, GravityAdjustPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GravityAdjustPayload decode(FriendlyByteBuf buffer) {
            return new GravityAdjustPayload(buffer.readVarInt(), buffer.readVarInt());
        }

        @Override
        public void encode(FriendlyByteBuf buffer, GravityAdjustPayload payload) {
            buffer.writeVarInt(payload.targetId());
            buffer.writeVarInt(payload.steps());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GravityAdjustPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !Ichorofgravity.isEnabled(player)
                    || payload.steps() == 0
                    || payload.steps() < -5 || payload.steps() > 5
                    || player.getData(IchorAttachments.GRAVITY_TARGET) != payload.targetId()) {
                return;
            }

            Entity entity = player.level().getEntity(payload.targetId());
            if (!(entity instanceof LivingEntity target)
                    || !target.isAlive()
                    || player.distanceToSqr(target) > 64.0) {
                player.setData(IchorAttachments.GRAVITY_TARGET, -1);
                GravityStatePayload.send(player, true, -1);
                return;
            }

            int requestedWeight = Math.max(Ichorofgravity.MIN_WEIGHT,
                    Math.min(Ichorofgravity.MAX_WEIGHT,
                            target.getData(IchorAttachments.GRAVITY_LEVEL) + payload.steps()));
            boolean misfire = IchorAbilityExperience.attempt(player, IchorAbilityExperience.Ability.WEIGHT);
            if (misfire && requestedWeight > 0) {
                if (target != player) {
                    Ichorofgravity.startTemporarySelfWeight(player);
                }
                target = player;
                player.sendOverlayMessage(Component.literal("Gravity slipped: the heavy weight hit you instead."));
            }
            int weight = target == player && misfire && requestedWeight > 0
                    ? Ichorofgravity.adjustWeight(player,
                            requestedWeight - player.getData(IchorAttachments.GRAVITY_LEVEL))
                    : Ichorofgravity.adjustWeight(target, payload.steps());
            String description = weight == 0 ? "normal" : weight > 0 ? "heavy " + weight : "light " + -weight;
            if (!misfire || requestedWeight <= 0) {
                player.sendOverlayMessage(Component.literal(
                        target.getDisplayName().getString() + " weight: " + description));
            }
        });
    }
}
