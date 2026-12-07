package yellowstack.ichor.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.GuiLayer;
import yellowstack.ichor.Ichor;

@EventBusSubscriber(modid = Ichor.MODID, value = Dist.CLIENT)
public final class IchorHud {
    private static final Identifier LAYER_ID = Identifier.fromNamespaceAndPath(Ichor.MODID, "ability_hud");
    private static final int LEFT = 8;
    private static final int TOP = 8;
    private static final int LINE_HEIGHT = 10;

    private IchorHud() {
    }

    @SubscribeEvent
    public static void registerLayer(RegisterGuiLayersEvent event) {
        event.registerAboveAll(LAYER_ID, IchorHud::render);
    }

    private static void render(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }

        boolean hasIchor = ClientInput.hasHudIchor();
        boolean active = ClientInput.isHudIchorActive();
        boolean gravity = ClientInput.isHudGravityIchor();
        boolean velocity = ClientInput.isHudVelocityIchor();
        var font = minecraft.font;
        Component ichorName = Component.translatable(!hasIchor ? "gui.ichor.hud.none"
                : gravity ? "gui.ichor.hud.gravity" : velocity
                        ? "gui.ichor.hud.velocity" : "gui.ichor.hud.swiftness");
        Component status = Component.translatable(active ? "gui.ichor.hud.enabled" : "gui.ichor.hud.disabled");
        graphics.text(font, Component.translatable("gui.ichor.hud.header", ichorName, status), LEFT, TOP,
                active ? 0xFFB8D9B8 : 0xFFC4C4C4);
        graphics.text(font, keyLine(IchorKeybinds.TOGGLE_ABILITY, Component.translatable("gui.ichor.hud.toggle")),
                LEFT, TOP + LINE_HEIGHT, 0xFFCACACA);

        if (gravity) {
            graphics.text(font, keyLine(IchorKeybinds.SECONDARY_ABILITY,
                            Component.translatable("gui.ichor.hud.telekinesis")), LEFT,
                    TOP + LINE_HEIGHT * 2, 0xFFCACACA);
            int cooldown = ClientInput.getHudBurstCooldownTicks();
            Component burst = cooldown > 0
                    ? Component.translatable("gui.ichor.hud.recharging", String.format(java.util.Locale.ROOT,
                            "%.1f", cooldown / 20.0))
                    : Component.translatable("gui.ichor.hud.gravity_burst");
            graphics.text(font, keyLine(IchorKeybinds.TERTIARY_ABILITY, burst), LEFT,
                    TOP + LINE_HEIGHT * 3, cooldown > 0 ? 0xFFB5B5B5 : 0xFFCACACA);
            if (ClientInput.isTelekinesisHolding()) {
                String distance = String.format(java.util.Locale.ROOT, "%.1f",
                        ClientInput.getTelekinesisDistance());
                graphics.text(font, Component.translatable("gui.ichor.hud.hold_distance", distance), LEFT,
                        TOP + LINE_HEIGHT * 4, 0xFF9E9E9E);
            }
            if (ClientInput.isMobChargeActive()) {
                int duration = ClientInput.getMobChargeDuration();
                float progress = Math.min(1.0F, ClientInput.getMobChargeTicks() / (float) duration);
                int y = TOP + LINE_HEIGHT * 5;
                graphics.text(font, Component.translatable("gui.ichor.hud.mob_charge",
                        Math.round(progress * 100.0F)), LEFT, y, 0xFFD8C28A);
                graphics.fill(LEFT, y + LINE_HEIGHT, LEFT + 96, y + LINE_HEIGHT + 3, 0x80606060);
                if (progress > 0.0F) {
                    graphics.fill(LEFT, y + LINE_HEIGHT, LEFT + Math.round(96 * progress),
                            y + LINE_HEIGHT + 3, 0xFFD8A94D);
                }
            }
        } else if (velocity) {
            graphics.text(font, keyLine(IchorKeybinds.SECONDARY_ABILITY,
                            Component.translatable("gui.ichor.hud.velocity_return")), LEFT,
                    TOP + LINE_HEIGHT * 2, 0xFFCACACA);
            graphics.text(font, keyLine(IchorKeybinds.TERTIARY_ABILITY,
                            Component.translatable("gui.ichor.hud.suppress_sprint")), LEFT,
                    TOP + LINE_HEIGHT * 3, 0xFFCACACA);
        } else {
            graphics.text(font, keyLine(minecraft.options.keyJump,
                            Component.translatable("gui.ichor.hud.water_jump")), LEFT,
                    TOP + LINE_HEIGHT * 2, 0xFFCACACA);
        }

    }

    private static Component keyLine(net.minecraft.client.KeyMapping key, Component ability) {
        return Component.translatable("gui.ichor.hud.key", key.getTranslatedKeyMessage(), ability);
    }
}
