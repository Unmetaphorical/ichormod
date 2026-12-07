package yellowstack.ichor.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import yellowstack.ichor.Ichor;
import yellowstack.ichor.network.ToggleAbilityPayload;
import yellowstack.ichor.network.GravityTelekinesisPayload;
import yellowstack.ichor.network.GravityBurstPayload;
import yellowstack.ichor.network.VelocityActionPayload;

@EventBusSubscriber(modid = Ichor.MODID, value = Dist.CLIENT)
public final class IchorKeybinds {
    public static final KeyMapping.Category ICHOR_CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(Ichor.MODID, "ichor"));

    public static final KeyMapping TOGGLE_ABILITY = new KeyMapping(
            "key.ichor.toggle_ability",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_R,
            ICHOR_CATEGORY
    );
    public static final KeyMapping SECONDARY_ABILITY = new KeyMapping(
            "key.ichor.secondary_ability",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_F,
            ICHOR_CATEGORY
    );
    public static final KeyMapping TERTIARY_ABILITY = new KeyMapping(
            "key.ichor.tertiary_ability",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_G,
            ICHOR_CATEGORY
    );

    private IchorKeybinds() {
    }

    @SubscribeEvent
    public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_ABILITY);
        event.register(SECONDARY_ABILITY);
        event.register(TERTIARY_ABILITY);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientInput.tickHudCooldown();
        while (TOGGLE_ABILITY.consumeClick()) {
            ClientPacketDistributor.sendToServer(new ToggleAbilityPayload());
        }
        while (SECONDARY_ABILITY.consumeClick()) {
            if (ClientInput.isVelocityAbilityActive()) {
                int action = Minecraft.getInstance().options.keyShift.isDown()
                        ? VelocityActionPayload.SAVE_OBJECTS : VelocityActionPayload.RETURN_OBJECTS;
                ClientPacketDistributor.sendToServer(new VelocityActionPayload(
                        action, -1));
                continue;
            }
            if (!ClientInput.isGravityAbilityActive()) {
                continue;
            }

            Minecraft minecraft = Minecraft.getInstance();
            if (ClientInput.isTelekinesisHoldingMob() && minecraft.options.keyShift.isDown()) {
                continue;
            }
            int entityId = -1;
            long blockPos = BlockPos.ZERO.asLong();
            boolean blockTarget = false;
            if (minecraft.hitResult instanceof EntityHitResult entityHit
                    && entityHit.getEntity() instanceof LivingEntity
                    && !(entityHit.getEntity() instanceof Player)) {
                entityId = entityHit.getEntity().getId();
            } else if (minecraft.hitResult instanceof BlockHitResult blockHit) {
                blockPos = blockHit.getBlockPos().asLong();
                blockTarget = true;
            }
            ClientPacketDistributor.sendToServer(
                    new GravityTelekinesisPayload(
                            entityId,
                            blockPos,
                            blockTarget,
                            minecraft.player != null && minecraft.player.isShiftKeyDown()
                    ));
        }
        while (TERTIARY_ABILITY.consumeClick()) {
            if (ClientInput.isVelocityAbilityActive()) {
                Minecraft minecraft = Minecraft.getInstance();
                int targetId = minecraft.hitResult instanceof EntityHitResult entityHit
                        && entityHit.getEntity() instanceof Player target && target != minecraft.player
                        ? target.getId() : -1;
                if (targetId >= 0) {
                    ClientPacketDistributor.sendToServer(new VelocityActionPayload(
                            VelocityActionPayload.SUPPRESS_PLAYER, targetId));
                }
            } else if (ClientInput.isGravityAbilityActive()) {
                ClientPacketDistributor.sendToServer(new GravityBurstPayload());
            }
        }
    }
}
