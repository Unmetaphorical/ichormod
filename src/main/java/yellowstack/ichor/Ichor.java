package yellowstack.ichor;

import com.mojang.logging.LogUtils;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import yellowstack.ichor.client.ClientInput;
import yellowstack.ichor.network.GravityAdjustPayload;
import yellowstack.ichor.network.GravityBurstPayload;
import yellowstack.ichor.network.GravityTelekinesisPayload;
import yellowstack.ichor.network.GravityStatePayload;
import yellowstack.ichor.network.GravityDistanceAdjustPayload;
import yellowstack.ichor.network.GravityHoldStatePayload;
import yellowstack.ichor.network.GravityMobChargePayload;
import yellowstack.ichor.network.GravityMobChargeStatePayload;
import yellowstack.ichor.network.VelocityActionPayload;
import yellowstack.ichor.network.IchorHudStatePayload;
import yellowstack.ichor.network.ConfirmIchorPayload;
import yellowstack.ichor.network.ToggleAbilityPayload;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;
import java.util.WeakHashMap;

@Mod(Ichor.MODID)
public class Ichor {
    public static final String MODID = "ichor";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final DeferredItem<Item> ICHOR_OF_SWIFTNESS = ITEMS.registerItem(
            "ichor_of_swiftness",
            Ichorofswiftness::new,
            props -> props.stacksTo(16)
    );
    public static final DeferredItem<Item> ICHOR_OF_GRAVITY = ITEMS.registerItem(
            "ichor_of_gravity",
            Ichorofgravity::new,
            props -> props.stacksTo(16)
    );
    public static final DeferredItem<Item> ICHOR_OF_VELOCITY = ITEMS.registerItem(
            "ichor_of_velocity",
            Ichorofvelocity::new,
            props -> props.stacksTo(16)
    );

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> ICHOR_TAB = CREATIVE_MODE_TABS.register(
            "ichor_tab",
            () -> CreativeModeTab.builder()
                    .withTabsBefore(CreativeModeTabs.COMBAT)
                    .icon(() -> ICHOR_OF_SWIFTNESS.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(ICHOR_OF_SWIFTNESS.get());
                        output.accept(ICHOR_OF_GRAVITY.get());
                        output.accept(ICHOR_OF_VELOCITY.get());
                    })
                    .build()
    );

    /** Client movement state is weakly keyed so disconnected player instances can be collected. */
    private final Map<Player, Ichorofswiftness.MovementState> movementStates =
            Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<UUID, Integer> uncontrolledSwiftUntil = new HashMap<>();

    public Ichor(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::onRegisterPayloads);
        modEventBus.addListener(Config::onLoad);

        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);
        IchorAttachments.ATTACHMENT_TYPES.register(modEventBus);

        NeoForge.EVENT_BUS.register(this);

        modContainer.registerConfig(ModConfig.Type.CLIENT, Config.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        if (Config.logDirtBlock) {
            LOGGER.info("DIRT BLOCK >> {}", BuiltInRegistries.BLOCK.getKey(Blocks.DIRT));
        }

        LOGGER.info("{}{}", Config.magicNumberIntroduction, Config.magicNumber);

        Config.items.forEach(item -> LOGGER.info("ITEM >> {}", item));
    }

    public void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(
                ConfirmIchorPayload.TYPE,
                ConfirmIchorPayload.STREAM_CODEC,
                ConfirmIchorPayload::handle
        );
        registrar.playToServer(
                ToggleAbilityPayload.TYPE,
                ToggleAbilityPayload.STREAM_CODEC,
                ToggleAbilityPayload::handle
        );
        registrar.playToServer(
                GravityAdjustPayload.TYPE,
                GravityAdjustPayload.STREAM_CODEC,
                GravityAdjustPayload::handle
        );
        registrar.playToServer(
                GravityTelekinesisPayload.TYPE,
                GravityTelekinesisPayload.STREAM_CODEC,
                GravityTelekinesisPayload::handle
        );
        registrar.playToServer(
                GravityDistanceAdjustPayload.TYPE,
                GravityDistanceAdjustPayload.STREAM_CODEC,
                GravityDistanceAdjustPayload::handle
        );
        registrar.playToServer(
                GravityMobChargePayload.TYPE,
                GravityMobChargePayload.STREAM_CODEC,
                GravityMobChargePayload::handle
        );
        registrar.playToServer(
                VelocityActionPayload.TYPE,
                VelocityActionPayload.STREAM_CODEC,
                VelocityActionPayload::handle
        );
        registrar.playToServer(
                GravityBurstPayload.TYPE,
                GravityBurstPayload.STREAM_CODEC,
                GravityBurstPayload::handle
        );
        registrar.playToClient(
                GravityStatePayload.TYPE,
                GravityStatePayload.STREAM_CODEC,
                GravityStatePayload::handle
        );
        registrar.playToClient(
                IchorHudStatePayload.TYPE,
                IchorHudStatePayload.STREAM_CODEC,
                IchorHudStatePayload::handle
        );
        registrar.playToClient(
                GravityHoldStatePayload.TYPE,
                GravityHoldStatePayload.STREAM_CODEC,
                GravityHoldStatePayload::handle
        );
        registrar.playToClient(
                GravityMobChargeStatePayload.TYPE,
                GravityMobChargeStatePayload.STREAM_CODEC,
                GravityMobChargeStatePayload::handle
        );
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ichor")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_ADMIN))
                .then(Commands.literal("bound")
                        .then(Commands.literal("set")
                                .then(Commands.argument("ichor", StringArgumentType.word())
                                        .suggests((context, builder) -> {
                                            builder.suggest("swiftness");
                                            builder.suggest("gravity");
                                            builder.suggest("velocity");
                                            return builder.buildFuture();
                                        })
                                        .executes(context -> bindIchor(
                                                context.getSource(),
                                                context.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(context, "ichor")))
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(context -> bindIchor(
                                                        context.getSource(),
                                                        EntityArgument.getPlayer(context, "player"),
                                                        StringArgumentType.getString(context, "ichor")))))))
                .then(Commands.literal("unbound")
                        .executes(context -> unbindIchor(
                                context.getSource(), context.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> unbindIchor(
                                        context.getSource(), EntityArgument.getPlayer(context, "player"))))));
    }

    private static int bindIchor(CommandSourceStack source,
                                 net.minecraft.server.level.ServerPlayer target,
                                 String ichorName) {
        ItemStack ichorStack = switch (ichorName.toLowerCase(Locale.ROOT)) {
            case "swiftness" -> ICHOR_OF_SWIFTNESS.get().getDefaultInstance();
            case "gravity" -> ICHOR_OF_GRAVITY.get().getDefaultInstance();
            case "velocity" -> ICHOR_OF_VELOCITY.get().getDefaultInstance();
            default -> null;
        };
        if (ichorStack == null) {
            source.sendFailure(Component.literal("Unknown Ichor. Choose swiftness, gravity, or velocity."));
            return 0;
        }

        clearBoundIchorState(target);
        target.setData(IchorAttachments.ICHOR_ITEM, ichorStack);
        target.setData(IchorAttachments.ICHOR_LOCKED, true);
        target.setData(IchorAttachments.ABILITY_ACTIVE, true);

        if (ichorStack.getItem() instanceof Ichorofswiftness) {
            Ichorofswiftness.applySpeed(target);
            GravityStatePayload.send(target, false, -1);
        } else if (ichorStack.getItem() instanceof Ichorofgravity) {
            GravityStatePayload.send(target, true, -1);
        } else {
            GravityStatePayload.send(target, false, -1);
        }
        IchorHudStatePayload.send(target);
        GravityHoldStatePayload.send(target, false, false, Ichorofgravity.DEFAULT_HOLD_DISTANCE);

        String ichorDisplayName = ichorStack.getHoverName().getString();
        source.sendSuccess(() -> Component.literal("Bound " + ichorDisplayName
                + " to " + target.getName().getString() + "."), false);
        if (source.getEntity() != target) {
            target.sendSystemMessage(Component.literal("An administrator bound "
                    + ichorDisplayName + " to you."));
        }
        return 1;
    }

    private static int unbindIchor(CommandSourceStack source,
                                   net.minecraft.server.level.ServerPlayer target) {
        clearBoundIchorState(target);
        target.setData(IchorAttachments.ICHOR_ITEM, ItemStack.EMPTY);
        target.setData(IchorAttachments.ICHOR_LOCKED, false);
        target.setData(IchorAttachments.ABILITY_ACTIVE, false);
        GravityStatePayload.send(target, false, -1);
        IchorHudStatePayload.send(target);
        GravityHoldStatePayload.send(target, false, false, Ichorofgravity.DEFAULT_HOLD_DISTANCE);

        source.sendSuccess(() -> Component.literal("Unbound Ichor from "
                + target.getName().getString() + "."), false);
        if (source.getEntity() != target) {
            target.sendSystemMessage(Component.literal("An administrator unbound your Ichor."));
        }
        return 1;
    }

    private static void clearBoundIchorState(net.minecraft.server.level.ServerPlayer player) {
        Ichorofgravity.releaseHeldObject(player, false);
        Ichorofvelocity.releaseCaughtObjects(player, false);
        Ichorofswiftness.removeSpeed(player);
        player.setData(IchorAttachments.GRAVITY_LEVEL, 0);
        player.setData(IchorAttachments.GRAVITY_TARGET, -1);
        Ichorofgravity.applyWeight(player, 0);
        player.setData(IchorAttachments.SELF_WEIGHT_TIMER, 0);
        player.setData(IchorAttachments.SELF_WEIGHT_PREVIOUS, 0);
        player.setData(IchorAttachments.SWIFTNESS_SUPPRESSION_TICKS, 0);
    }

    @SubscribeEvent
    public void onPlayerClone(PlayerEvent.Clone event) {
        Player original = event.getOriginal();
        Player clone = event.getEntity();
        if (original instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            Ichorofgravity.releaseHeldObject(serverPlayer, false);
            Ichorofvelocity.releaseCaughtObjects(serverPlayer, false);
        }

        clone.setData(IchorAttachments.ICHOR_ITEM, original.getData(IchorAttachments.ICHOR_ITEM).copy());
        clone.setData(IchorAttachments.ICHOR_LOCKED, original.getData(IchorAttachments.ICHOR_LOCKED));
        clone.setData(IchorAttachments.ABILITY_ACTIVE, original.getData(IchorAttachments.ABILITY_ACTIVE));
        clone.setData(IchorAttachments.GRAVITY_LEVEL, original.getData(IchorAttachments.GRAVITY_LEVEL));
        clone.setData(IchorAttachments.GRAVITY_TARGET, -1);
        clone.setData(IchorAttachments.SWIFTNESS_EXPERIENCE,
                original.getData(IchorAttachments.SWIFTNESS_EXPERIENCE));
        clone.setData(IchorAttachments.TELEKINESIS_EXPERIENCE,
                original.getData(IchorAttachments.TELEKINESIS_EXPERIENCE));
        clone.setData(IchorAttachments.WEIGHT_EXPERIENCE,
                original.getData(IchorAttachments.WEIGHT_EXPERIENCE));
        clone.setData(IchorAttachments.BURST_EXPERIENCE,
                original.getData(IchorAttachments.BURST_EXPERIENCE));
        clone.setData(IchorAttachments.VELOCITY_EXPERIENCE,
                original.getData(IchorAttachments.VELOCITY_EXPERIENCE));
        clone.setData(IchorAttachments.SELF_WEIGHT_TIMER,
                original.getData(IchorAttachments.SELF_WEIGHT_TIMER));
        clone.setData(IchorAttachments.SELF_WEIGHT_PREVIOUS,
                original.getData(IchorAttachments.SELF_WEIGHT_PREVIOUS));
        clone.setData(IchorAttachments.SWIFTNESS_SUPPRESSION_TICKS,
                original.getData(IchorAttachments.SWIFTNESS_SUPPRESSION_TICKS));
        if (clone instanceof net.minecraft.world.entity.LivingEntity living) {
            Ichorofgravity.applyWeight(living, living.getData(IchorAttachments.GRAVITY_LEVEL));
        }
        if (clone instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            boolean gravityActive = Ichorofgravity.isEnabled(serverPlayer);
            GravityStatePayload.send(serverPlayer, gravityActive, -1);
            IchorHudStatePayload.send(serverPlayer);
            GravityHoldStatePayload.send(serverPlayer, false, false, Ichorofgravity.DEFAULT_HOLD_DISTANCE);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            boolean gravityActive = Ichorofgravity.isEnabled(player);
            GravityStatePayload.send(player, gravityActive,
                    gravityActive ? player.getData(IchorAttachments.GRAVITY_TARGET) : -1);
            IchorHudStatePayload.send(player);
            GravityHoldStatePayload.send(player, false, false, Ichorofgravity.DEFAULT_HOLD_DISTANCE);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            Ichorofgravity.releaseHeldObject(player, false);
            Ichorofvelocity.releaseCaughtObjects(player, false);
            Ichorofgravity.clearPlayerState(player);
        }
    }

    @SubscribeEvent
    public void onThrownBlockRemoved(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        Ichorofgravity.onThrownBlockRemoved(event);
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        boolean clientSide = player.level().isClientSide();

        if (!clientSide) {
            net.minecraft.server.level.ServerPlayer serverPlayer =
                    player instanceof net.minecraft.server.level.ServerPlayer p ? p : null;
            if (serverPlayer != null) {
                Ichorofgravity.tickTelekinesis(serverPlayer);
                Ichorofvelocity.tick(serverPlayer);
                Ichorofgravity.tickTemporarySelfWeight(serverPlayer);
                Ichorofvelocity.tickSprintSuppression(serverPlayer);
            }
            // SERVER: sole owner of the speed attribute (it syncs to the client automatically).
            if (!Ichorofswiftness.isEnabled(player)) {
                Ichorofswiftness.removeSpeed(player);
                if (serverPlayer != null) {
                    uncontrolledSwiftUntil.remove(serverPlayer.getUUID());
                }
                return;
            }
            Ichorofswiftness.applySpeed(player);
            if (serverPlayer != null) {
                tickSwiftnessControl(serverPlayer);
                double horizontalSpeed = player.getDeltaMovement().horizontalDistance();
                if (!uncontrolledSwiftUntil.containsKey(serverPlayer.getUUID())
                        && player.getData(IchorAttachments.SWIFTNESS_SUPPRESSION_TICKS) <= 0
                        && horizontalSpeed > 0.15 && player.tickCount % 100 == 0
                        && IchorAbilityExperience.attempt(serverPlayer, IchorAbilityExperience.Ability.SWIFTNESS)) {
                    uncontrolledSwiftUntil.put(serverPlayer.getUUID(), player.tickCount + 40);
                    Vec3 direction = horizontalDirection(player);
                    player.setDeltaMovement(direction.x * 3.6, player.getDeltaMovement().y, direction.z * 3.6);
                    serverPlayer.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                            "Swiftness slipped! You have lost control."));
                }
            }
            // Server never touches velocity; it only prevents fall damage while skimming.
            if (!player.isShiftKeyDown() && Ichorofswiftness.isOverWater(player)) {
                player.fallDistance = 0.0F;
            }
            return;
        }

        // CLIENT: the server-synced modifier is the enabled flag and owns the attribute.
        if (!Ichorofswiftness.hasSpeedActive(player)) {
            movementStates.remove(player);
            return;
        }
        Ichorofswiftness.MovementState state = movementStates.computeIfAbsent(
                player, p -> new Ichorofswiftness.MovementState());
        Ichorofswiftness.tickMovement(
                player,
                state,
                ClientInput.isJumpDown(),
                ClientInput.movementDirection(player)
        );
    }

    private void tickSwiftnessControl(net.minecraft.server.level.ServerPlayer player) {
        Integer until = uncontrolledSwiftUntil.get(player.getUUID());
        if (until == null) {
            return;
        }
        if (player.tickCount >= until) {
            uncontrolledSwiftUntil.remove(player.getUUID());
            return;
        }

        Vec3 direction = horizontalDirection(player);
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(direction.x * 3.6, motion.y, direction.z * 3.6);
        if (player.horizontalCollision && player.level() instanceof net.minecraft.server.level.ServerLevel level) {
            float impactDamage = (float) Math.min(30.0, 10.0 + motion.horizontalDistance() * 4.0);
            player.hurtServer(level, player.damageSources().flyIntoWall(), impactDamage);
            uncontrolledSwiftUntil.remove(player.getUUID());
            player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                    "You slammed into a wall while Swiftness was out of control."));
        }
    }

    private static Vec3 horizontalDirection(Player player) {
        Vec3 motion = player.getDeltaMovement();
        Vec3 direction = new Vec3(motion.x, 0.0, motion.z);
        if (direction.lengthSqr() < 1.0e-4) {
            Vec3 look = player.getLookAngle();
            direction = new Vec3(look.x, 0.0, look.z);
        }
        if (direction.lengthSqr() < 1.0e-4) {
            return new Vec3(0.0, 0.0, 1.0);
        }
        return direction.normalize();
    }

    @SubscribeEvent
    public void onEntityInteract(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (!(event.getTarget() instanceof net.minecraft.world.entity.LivingEntity target)) {
            return;
        }

        if (player.level().isClientSide()) {
            if (ClientInput.isGravityAbilityActive()) {
                ClientInput.setGravityTarget(target.getId());
                event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                event.setCanceled(true);
            }
            return;
        }

        if (!Ichorofgravity.isEnabled(player)) {
            return;
        }
        player.setData(IchorAttachments.GRAVITY_TARGET, target.getId());
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            GravityStatePayload.send(serverPlayer, true, target.getId());
            serverPlayer.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                    "Gravity target: " + target.getDisplayName().getString()
                            + " (scroll to change weight)"));
        }
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public void onGravityFall(net.neoforged.neoforge.event.entity.living.LivingFallEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        int weight = event.getEntity().getData(IchorAttachments.GRAVITY_LEVEL);
        if (weight < Ichorofgravity.CRATER_WEIGHT || event.getDistance() < Ichorofgravity.CRATER_MIN_FALL) {
            return;
        }
        event.setDamageMultiplier(event.getDamageMultiplier() * (1.0F + (weight - 2) * 0.25F));
        if (event.getEntity().level() instanceof net.minecraft.server.level.ServerLevel serverLevel
                && serverLevel.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.MOB_GRIEFING)) {
            Ichorofgravity.makeImpactCrater(event.getEntity());
        }
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
    }

    @EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
    static class ClientModEvents {
        @SubscribeEvent
        static void onClientSetup(FMLClientSetupEvent event) {
        }

        @SubscribeEvent
        static void onMouseScroll(net.neoforged.neoforge.client.event.InputEvent.MouseScrollingEvent event) {
            if (!ClientInput.isGravityAbilityActive()) {
                return;
            }
            double scroll = event.getScrollDeltaY();
            if (scroll == 0.0) {
                return;
            }
            int steps = (int) Math.signum(scroll) * Math.max(1, (int) Math.abs(scroll));
            steps = Math.max(-5, Math.min(5, steps));
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.options.keyShift.isDown() && ClientInput.isTelekinesisHolding()) {
                net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                        new GravityDistanceAdjustPayload(steps));
                if (ClientInput.isTelekinesisHoldingMob()) {
                    ClientInput.suppressMobChargeUntilShiftRelease();
                    ClientInput.setMobChargeRequested(false);
                    ClientInput.setMobChargeState(false, 0, Ichorofgravity.MOB_CHARGE_DURATION_TICKS);
                    net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                            new GravityMobChargePayload(false, true));
                }
                event.setCanceled(true);
                return;
            }
            if (ClientInput.getGravityTarget() < 0) {
                return;
            }
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                    new GravityAdjustPayload(ClientInput.getGravityTarget(), steps));
            event.setCanceled(true);
        }

        @SubscribeEvent
        static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
            ClientInput.tickMobCharge();
            Minecraft minecraft = Minecraft.getInstance();
            boolean shiftDown = minecraft.options.keyShift.isDown();
            if (!shiftDown) {
                ClientInput.clearMobChargeSuppression();
            }
            boolean shouldCharge = ClientInput.isGravityAbilityActive()
                    && ClientInput.isTelekinesisHoldingMob()
                    && shiftDown
                    && !ClientInput.isMobChargeSuppressed();
            if (shouldCharge != ClientInput.isMobChargeRequested()) {
                ClientInput.setMobChargeRequested(shouldCharge);
                net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(
                        new GravityMobChargePayload(shouldCharge, false));
            }
        }
    }
}
