package yellowstack.ichor;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import yellowstack.ichor.client.ConfirmIchorScreen;
import yellowstack.ichor.network.IchorHudStatePayload;
import yellowstack.ichor.network.GravityHoldStatePayload;
import yellowstack.ichor.network.GravityMobChargeStatePayload;
import yellowstack.ichor.IchorAbilityExperience;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Ichorofgravity extends Item {
    public static final Identifier GRAVITY_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(Ichor.MODID, "ichor_of_gravity_weight");
    public static final Identifier SPEED_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(Ichor.MODID, "ichor_of_gravity_speed");

    public static final int MIN_WEIGHT = -4;
    public static final int MAX_WEIGHT = 5;
    public static final int CRATER_WEIGHT = 4;
    public static final double CRATER_MIN_FALL = 4.0;
    private static final double TELEKINESIS_REACH = 8.0;
    public static final double DEFAULT_HOLD_DISTANCE = 3.0;
    private static final double MIN_HOLD_DISTANCE = 1.5;
    private static final double MAX_HOLD_DISTANCE = 8.0;
    private static final double HOLD_DISTANCE_STEP = 0.5;
    private static final double THROW_SPEED = 2.6;
    private static final int BURST_COOLDOWN_TICKS = 80;
    private static final int BURST_BLOCK_LIMIT = 22;
    private static final int MAX_TREE_BLOCKS = 128;
    public static final int MOB_CHARGE_DURATION_TICKS = 60;
    public static final int SELF_WEIGHT_DURATION_TICKS = 20 * 15;

    private record HeldObject(Entity entity, boolean wasNoGravity, boolean wasNoAi, BlockState blockState) {}
    private record TreeBlock(BlockPos pos, BlockState state) {}
    private record HeldBlockPart(FallingBlockEntity entity, Vec3 offset, BlockState state) {}

    private static final class HeldBlockGroup {
        private final List<HeldBlockPart> parts;
        private Vec3 center;
        private Vec3 velocity = Vec3.ZERO;

        private HeldBlockGroup(List<HeldBlockPart> parts, Vec3 center) {
            this.parts = parts;
            this.center = center;
        }
    }

    private static final Map<UUID, HeldObject> HELD_OBJECTS = new HashMap<>();
    private static final Map<UUID, HeldBlockGroup> HELD_BLOCK_GROUPS = new HashMap<>();
    private static final Map<UUID, Double> HOLD_DISTANCES = new HashMap<>();
    private static final Map<UUID, Integer> MOB_CHARGE_START_TICKS = new HashMap<>();
    private static final Map<Integer, BlockState> THROWN_BLOCKS = new HashMap<>();
    private static final Map<UUID, Integer> BURST_COOLDOWNS = new HashMap<>();

    public Ichorofgravity(Properties properties) {
        super(properties);
    }

    public static boolean isEnabled(Player player) {
        return Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED))
                && Boolean.TRUE.equals(player.getData(IchorAttachments.ABILITY_ACTIVE))
                && player.getData(IchorAttachments.ICHOR_ITEM).getItem() instanceof Ichorofgravity;
    }

    public static int getBurstCooldownRemaining(ServerPlayer player) {
        return Math.max(0, BURST_COOLDOWNS.getOrDefault(player.getUUID(), 0) - player.tickCount);
    }

    public static void startTemporarySelfWeight(ServerPlayer player) {
        if (player.getData(IchorAttachments.SELF_WEIGHT_TIMER) <= 0) {
            player.setData(IchorAttachments.SELF_WEIGHT_PREVIOUS,
                    player.getData(IchorAttachments.GRAVITY_LEVEL));
        }
        player.setData(IchorAttachments.SELF_WEIGHT_TIMER, SELF_WEIGHT_DURATION_TICKS);
    }

    public static void tickTemporarySelfWeight(ServerPlayer player) {
        int remaining = player.getData(IchorAttachments.SELF_WEIGHT_TIMER);
        if (remaining <= 0) {
            return;
        }
        remaining--;
        player.setData(IchorAttachments.SELF_WEIGHT_TIMER, remaining);
        if (remaining == 0) {
            int previousWeight = player.getData(IchorAttachments.SELF_WEIGHT_PREVIOUS);
            player.setData(IchorAttachments.GRAVITY_LEVEL, previousWeight);
            player.setData(IchorAttachments.SELF_WEIGHT_PREVIOUS, 0);
            applyWeight(player, previousWeight);
            player.sendOverlayMessage(Component.literal("The temporary weight on you has worn off."));
        }
    }

    /** Adjusts a target by scroll-wheel steps and persists its chosen weight. */
    public static int adjustWeight(LivingEntity target, int steps) {
        int oldLevel = target.getData(IchorAttachments.GRAVITY_LEVEL);
        int newLevel = Math.max(MIN_WEIGHT, Math.min(MAX_WEIGHT, oldLevel + steps));
        target.setData(IchorAttachments.GRAVITY_LEVEL, newLevel);
        applyWeight(target, newLevel);
        if (newLevel != oldLevel) {
            target.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.45F,
                    0.8F + (newLevel - MIN_WEIGHT) * 0.08F);
        }
        return newLevel;
    }

    public static void applyWeight(LivingEntity target, int level) {
        setModifier(target.getAttribute(Attributes.GRAVITY), GRAVITY_MODIFIER_ID, gravityScale(level));
        setModifier(target.getAttribute(Attributes.MOVEMENT_SPEED), SPEED_MODIFIER_ID, speedScale(level));
    }

    private static double gravityScale(int level) {
        if (level > 0) {
            return level * 0.30;
        }
        return Math.max(-0.80, level * 0.20);
    }

    private static double speedScale(int level) {
        if (level > 0) {
            return -Math.min(0.60, level * 0.12);
        }
        return Math.min(0.48, -level * 0.12);
    }

    private static void setModifier(AttributeInstance attribute, Identifier id, double amount) {
        if (attribute == null) {
            return;
        }
        attribute.removeModifier(id);
        if (amount != 0.0) {
            attribute.addPermanentModifier(new AttributeModifier(
                    id,
                    amount,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
    }

    public static void useTelekinesis(ServerPlayer player, int entityId, BlockPos blockPos, boolean blockTarget, boolean drop) {
        if (!isEnabled(player)) {
            return;
        }

        if (HELD_OBJECTS.containsKey(player.getUUID()) || HELD_BLOCK_GROUPS.containsKey(player.getUUID())) {
            releaseHeldObject(player, !drop);
            return;
        }

        if (blockTarget) {
            pickUpBlock(player, blockPos);
            return;
        }

        Entity target = player.level().getEntity(entityId);
        if (!(target instanceof LivingEntity living)
                || target instanceof Player
                || !target.isAlive()
                || player.distanceToSqr(target) > TELEKINESIS_REACH * TELEKINESIS_REACH
                || !player.hasLineOfSight(target)) {
            return;
        }

        if (IchorAbilityExperience.attempt(player, IchorAbilityExperience.Ability.TELEKINESIS)) {
            TamableAnimal pet = player.level().getEntitiesOfClass(TamableAnimal.class,
                            player.getBoundingBox().inflate(6.0), animal -> animal != target
                                    && animal.isAlive() && animal.getOwner() == player)
                    .stream()
                    .min(java.util.Comparator.comparingDouble(player::distanceToSqr))
                    .orElse(null);
            if (pet != null) {
                player.sendOverlayMessage(Component.literal("Telekinesis misfired and grabbed your nearby pet."));
                holdEntity(player, pet);
                return;
            }
            target.setDeltaMovement(target.getDeltaMovement().add(0.0, 0.45, 0.0));
            target.needsSync = true;
            player.sendOverlayMessage(Component.literal("Telekinesis fizzled. Keep practicing for better control."));
            return;
        }
        holdEntity(player, target);
    }

    private static void holdEntity(ServerPlayer player, Entity entity) {
        boolean wasNoGravity = entity.isNoGravity();
        boolean wasNoAi = entity instanceof Mob mob && mob.isNoAi();
        entity.setNoGravity(true);
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
        }
        HELD_OBJECTS.put(player.getUUID(), new HeldObject(entity, wasNoGravity, wasNoAi, null));
        beginHolding(player);
        moveHeldObject(player, entity);
        playTelekinesisSound(entity, SoundEvents.BEACON_ACTIVATE, 0.7F, 1.45F);
        player.sendOverlayMessage(Component.literal("Telekinesis: F throws, Shift+F places or drops"));
    }

    private static void pickUpBlock(ServerPlayer player, BlockPos pos) {
        HitResult rayHit = player.pick(TELEKINESIS_REACH, 0.0F, false);
        if (!(rayHit instanceof BlockHitResult blockHit) || !blockHit.getBlockPos().equals(pos)) {
            return;
        }
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > TELEKINESIS_REACH * TELEKINESIS_REACH) {
            return;
        }
        Level level = player.level();
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()
                || state.getDestroySpeed(level, pos) < 0.0) {
            return;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }

        List<TreeBlock> tree = collectTreeBlocks(serverLevel, pos);
        if (tree == null) {
            player.sendOverlayMessage(Component.literal("That tree is too large to lift (limit: "
                    + MAX_TREE_BLOCKS + " blocks)."));
            return;
        }
        if (IchorAbilityExperience.attempt(player, IchorAbilityExperience.Ability.TELEKINESIS)) {
            burstTree(player, serverLevel, tree);
            return;
        }
        if (tree.size() > 1) {
            holdBlockGroup(player, serverLevel, tree);
            return;
        }

        FallingBlockEntity fallingBlock = FallingBlockEntity.fall(serverLevel, pos, state);
        boolean wasNoGravity = fallingBlock.isNoGravity();
        fallingBlock.setNoGravity(true);
        fallingBlock.dropItem = false;
        HELD_OBJECTS.put(player.getUUID(), new HeldObject(fallingBlock, wasNoGravity, false, fallingBlock.getBlockState()));
        beginHolding(player);
        moveHeldObject(player, fallingBlock);
        playTelekinesisSound(fallingBlock, SoundEvents.BEACON_ACTIVATE, 0.7F, 1.45F);
        player.sendOverlayMessage(Component.literal("Telekinesis: F throws, Shift+F places or drops"));
    }

    public static void tickTelekinesis(ServerPlayer player) {
        if (!isEnabled(player)) {
            releaseHeldObject(player, false);
            return;
        }
        HeldBlockGroup group = HELD_BLOCK_GROUPS.get(player.getUUID());
        if (group != null) {
            tickHeldBlockGroup(player, group);
            return;
        }
        HeldObject held = HELD_OBJECTS.get(player.getUUID());
        if (held == null) {
            return;
        }
        Entity entity = held.entity();
        if (entity.isRemoved() || entity.level() != player.level()) {
            HELD_OBJECTS.remove(player.getUUID());
            endHolding(player);
            if (held.blockState() != null && entity.level() instanceof ServerLevel serverLevel) {
                placeOrDropBlock(serverLevel, entity.blockPosition(), held.blockState());
            }
            return;
        }

        moveHeldObject(player, entity);
        syncMobCharge(player);
        if (player.level() instanceof ServerLevel serverLevel && player.tickCount % 3 == 0) {
            serverLevel.sendParticles(ParticleTypes.ENCHANT,
                    entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(),
                    5, 0.3, 0.3, 0.3, 0.08);
        }
    }

    private static void moveHeldObject(ServerPlayer player, Entity entity) {
        Vec3 holdPoint = player.getEyePosition().add(player.getLookAngle().scale(holdDistance(player)));
        Vec3 currentCenter = entity.position().add(0.0, entity.getBbHeight() * 0.5, 0.0);
        Vec3 offset = holdPoint.subtract(currentCenter);
        Vec3 velocity = entity.getDeltaMovement().scale(0.62).add(offset.scale(0.18));
        double maxSpeed = entity instanceof FallingBlockEntity ? 0.85 : 1.0;
        if (velocity.lengthSqr() > maxSpeed * maxSpeed) {
            velocity = velocity.normalize().scale(maxSpeed);
        }
        if (entity instanceof FallingBlockEntity) {
            // Falling blocks use their normal tick physics to follow the spring motion.
            entity.setDeltaMovement(velocity);
        } else {
            // No-AI mobs skip LivingEntity.travel(), so drive held living entities through
            // Minecraft's collision-aware move step ourselves while telekinesis owns them.
            entity.move(MoverType.SELF, velocity);
            entity.setDeltaMovement(Vec3.ZERO);
        }
        entity.fallDistance = 0.0F;
        if (!entity.level().isClientSide()) {
            // Keep mob and block motion equally responsive to remote clients while held.
            entity.setPos(entity.getX(), entity.getY(), entity.getZ());
            entity.needsSync = true;
        }
    }

    public static void releaseHeldObject(ServerPlayer player, boolean throwObject) {
        HeldBlockGroup group = HELD_BLOCK_GROUPS.remove(player.getUUID());
        if (group != null) {
            releaseBlockGroup(player, group, throwObject);
            endHolding(player);
            return;
        }
        HeldObject held = HELD_OBJECTS.remove(player.getUUID());
        if (held == null) {
            return;
        }
        endHolding(player);

        Entity entity = held.entity();
        if (entity.isRemoved()) {
            return;
        }
        if (held.blockState() != null && entity instanceof FallingBlockEntity fallingBlock) {
            fallingBlock.setNoGravity(held.wasNoGravity());
            if (throwObject) {
                launchBlock(player, fallingBlock, held.blockState(), player.getLookAngle().scale(THROW_SPEED).add(0.0, 0.35, 0.0));
            } else {
                if (tryPlaceBlock(player.level(), fallingBlock.blockPosition(), held.blockState(), 2)) {
                    fallingBlock.discard();
                    playTelekinesisSound(fallingBlock, SoundEvents.STONE_PLACE, 0.65F, 1.25F);
                } else {
                    fallingBlock.setNoGravity(false);
                    fallingBlock.dropItem = false;
                    THROWN_BLOCKS.put(fallingBlock.getId(), held.blockState());
                    playTelekinesisSound(fallingBlock, SoundEvents.STONE_PLACE, 0.65F, 1.0F);
                }
            }
            return;
        }
        entity.setNoGravity(held.wasNoGravity());
        if (entity instanceof Mob mob) {
            mob.setNoAi(held.wasNoAi());
        }
        if (throwObject) {
            Vec3 look = player.getLookAngle();
            entity.setDeltaMovement(look.scale(THROW_SPEED).add(0.0, 0.35, 0.0));
            entity.fallDistance = 0.0F;
            entity.setPos(entity.getX(), entity.getY(), entity.getZ());
            entity.needsSync = true;
            playTelekinesisSound(entity, SoundEvents.TRIDENT_THROW, 0.8F, 0.9F);
            if (player.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.ENCHANT,
                        entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(),
                        24, 0.35, 0.35, 0.35, 0.18);
            }
        } else {
            entity.setDeltaMovement(Vec3.ZERO);
            entity.needsSync = true;
            playTelekinesisSound(entity, SoundEvents.BEACON_DEACTIVATE, 0.55F, 1.2F);
        }
    }

    private static void launchBlock(ServerPlayer player, FallingBlockEntity block, BlockState state, Vec3 velocity) {
        block.dropItem = false;
        THROWN_BLOCKS.put(block.getId(), state);
        block.setDeltaMovement(velocity);
        block.fallDistance = 0.0F;
        block.setPos(block.getX(), block.getY(), block.getZ());
        block.needsSync = true;
        playTelekinesisSound(block, SoundEvents.TRIDENT_THROW, 0.8F, 0.9F);
    }

    private static List<TreeBlock> collectTreeBlocks(ServerLevel level, BlockPos root) {
        BlockState rootState = level.getBlockState(root);
        if (!isTreeBlock(rootState)) {
            return List.of(new TreeBlock(root.immutable(), rootState));
        }

        ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        List<TreeBlock> blocks = new ArrayList<>();
        pending.add(root.immutable());
        visited.add(root.immutable());

        while (!pending.isEmpty()) {
            BlockPos pos = pending.removeFirst();
            BlockState state = level.getBlockState(pos);
            if (!isTreeBlock(state) || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                    || state.getDestroySpeed(level, pos) < 0.0) {
                continue;
            }
            blocks.add(new TreeBlock(pos, state));
            if (blocks.size() > MAX_TREE_BLOCKS) {
                return null;
            }

            // Leaves can touch diagonally, so include all 26 neighbouring block cells.
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        if (x == 0 && y == 0 && z == 0) {
                            continue;
                        }
                        BlockPos neighbour = pos.offset(x, y, z);
                        if (visited.contains(neighbour) || !isTreeBlock(level.getBlockState(neighbour))) {
                            continue;
                        }
                        visited.add(neighbour.immutable());
                        pending.addLast(neighbour.immutable());
                    }
                }
            }
        }
        return blocks.isEmpty() ? List.of(new TreeBlock(root.immutable(), rootState)) : blocks;
    }

    private static boolean isTreeBlock(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES);
    }

    private static void burstTree(ServerPlayer player, ServerLevel level, List<TreeBlock> blocks) {
        if (blocks.isEmpty()) {
            return;
        }
        Vec3 center = Vec3.ZERO;
        for (TreeBlock block : blocks) {
            center = center.add(Vec3.atCenterOf(block.pos()));
        }
        center = center.scale(1.0 / blocks.size());
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 0.75F, 1.35F);
        level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z,
                1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.ENCHANT, center.x, center.y, center.z,
                Math.min(64, blocks.size() * 2), 0.8, 0.8, 0.8, 0.2);

        for (TreeBlock block : blocks) {
            FallingBlockEntity falling = FallingBlockEntity.fall(level, block.pos(), block.state());
            falling.dropItem = false;
            THROWN_BLOCKS.put(falling.getId(), block.state());
            Vec3 away = Vec3.atCenterOf(block.pos()).subtract(center);
            if (away.lengthSqr() < 1.0e-4) {
                double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
                away = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
            }
            Vec3 horizontal = new Vec3(away.x, 0.0, away.z);
            if (horizontal.lengthSqr() < 1.0e-4) {
                horizontal = new Vec3(0.0, 0.0, 1.0);
            }
            horizontal = horizontal.normalize().scale(1.0 + level.getRandom().nextDouble() * 1.3);
            falling.setDeltaMovement(horizontal.x, 0.45 + level.getRandom().nextDouble() * 0.9, horizontal.z);
            falling.fallDistance = 0.0F;
        }
        player.sendOverlayMessage(Component.literal("Telekinesis slipped! Your tree burst apart."));
    }

    private static void holdBlockGroup(ServerPlayer player, ServerLevel level, List<TreeBlock> blocks) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (TreeBlock block : blocks) {
            BlockPos pos = block.pos();
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        Vec3 center = new Vec3((minX + maxX + 1) * 0.5, (minY + maxY + 1) * 0.5,
                (minZ + maxZ + 1) * 0.5);
        List<HeldBlockPart> parts = new ArrayList<>(blocks.size());
        for (TreeBlock block : blocks) {
            FallingBlockEntity entity = FallingBlockEntity.fall(level, block.pos(), block.state());
            entity.setNoGravity(true);
            entity.noPhysics = true;
            entity.dropItem = false;
            Vec3 offset = new Vec3(block.pos().getX() + 0.5 - center.x,
                    block.pos().getY() + 0.5 - center.y, block.pos().getZ() + 0.5 - center.z);
            parts.add(new HeldBlockPart(entity, offset, block.state()));
        }
        HeldBlockGroup group = new HeldBlockGroup(parts, center);
        HELD_BLOCK_GROUPS.put(player.getUUID(), group);
        beginHolding(player);
        moveHeldBlockGroup(player, group);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.BEACON_ACTIVATE,
                SoundSource.PLAYERS, 0.8F, 1.3F);
        player.sendOverlayMessage(Component.literal("Telekinesis lifted " + blocks.size()
                + " tree blocks: F throws, Shift+F drops"));
    }

    private static void tickHeldBlockGroup(ServerPlayer player, HeldBlockGroup group) {
        if (group.parts.stream().anyMatch(part -> part.entity().isRemoved()
                || part.entity().level() != player.level())) {
            releaseBlockGroup(player, group, false);
            HELD_BLOCK_GROUPS.remove(player.getUUID());
            endHolding(player);
            return;
        }
        moveHeldBlockGroup(player, group);
        if (player.level() instanceof ServerLevel level && player.tickCount % 3 == 0) {
            int count = Math.min(32, Math.max(8, group.parts.size() / 2));
            level.sendParticles(ParticleTypes.ENCHANT, group.center.x, group.center.y, group.center.z,
                    count, 0.8, 0.8, 0.8, 0.12);
        }
    }

    private static void moveHeldBlockGroup(ServerPlayer player, HeldBlockGroup group) {
        Vec3 holdPoint = player.getEyePosition().add(player.getLookAngle().scale(holdDistance(player)));
        Vec3 offset = holdPoint.subtract(group.center);
        group.velocity = group.velocity.scale(0.62).add(offset.scale(0.18));
        double maxSpeed = 0.85;
        if (group.velocity.lengthSqr() > maxSpeed * maxSpeed) {
            group.velocity = group.velocity.normalize().scale(maxSpeed);
        }
        group.center = group.center.add(group.velocity);
        for (HeldBlockPart part : group.parts) {
            FallingBlockEntity entity = part.entity();
            entity.setPos(group.center.x + part.offset().x,
                    group.center.y + part.offset().y - 0.5, group.center.z + part.offset().z);
            entity.setDeltaMovement(Vec3.ZERO);
            entity.fallDistance = 0.0F;
            entity.needsSync = true;
        }
    }

    private static void beginHolding(ServerPlayer player) {
        HOLD_DISTANCES.put(player.getUUID(), DEFAULT_HOLD_DISTANCE);
        HeldObject held = HELD_OBJECTS.get(player.getUUID());
        boolean holdingMob = held != null && held.entity() instanceof LivingEntity && !(held.entity() instanceof Player);
        GravityHoldStatePayload.send(player, true, holdingMob, DEFAULT_HOLD_DISTANCE);
    }

    private static void endHolding(ServerPlayer player) {
        HOLD_DISTANCES.remove(player.getUUID());
        MOB_CHARGE_START_TICKS.remove(player.getUUID());
        GravityHoldStatePayload.send(player, false, false, DEFAULT_HOLD_DISTANCE);
        GravityMobChargeStatePayload.send(player, false, 0, MOB_CHARGE_DURATION_TICKS);
    }

    private static double holdDistance(ServerPlayer player) {
        return HOLD_DISTANCES.getOrDefault(player.getUUID(), DEFAULT_HOLD_DISTANCE);
    }

    public static void adjustTelekinesisDistance(ServerPlayer player, int steps) {
        UUID playerId = player.getUUID();
        if (!isEnabled(player) || (!HELD_OBJECTS.containsKey(playerId) && !HELD_BLOCK_GROUPS.containsKey(playerId))) {
            return;
        }
        int safeSteps = Math.max(-10, Math.min(10, steps));
        double distance = Math.max(MIN_HOLD_DISTANCE, Math.min(MAX_HOLD_DISTANCE,
                holdDistance(player) + safeSteps * HOLD_DISTANCE_STEP));
        HOLD_DISTANCES.put(playerId, distance);
        HeldObject held = HELD_OBJECTS.get(playerId);
        boolean holdingMob = held != null && held.entity() instanceof LivingEntity;
        GravityHoldStatePayload.send(player, true, holdingMob, distance);
    }

    public static void setMobCharge(ServerPlayer player, boolean charging, boolean cancel) {
        UUID playerId = player.getUUID();
        if (!isEnabled(player)) {
            return;
        }
        HeldObject held = HELD_OBJECTS.get(playerId);
        if (held == null || !(held.entity() instanceof LivingEntity mob) || mob instanceof Player) {
            return;
        }

        if (charging) {
            int startTick = MOB_CHARGE_START_TICKS.computeIfAbsent(playerId, ignored -> player.tickCount);
            GravityMobChargeStatePayload.send(player, true,
                    Math.max(0, player.tickCount - startTick), MOB_CHARGE_DURATION_TICKS);
            return;
        }

        Integer startTick = MOB_CHARGE_START_TICKS.remove(playerId);
        if (startTick == null) {
            return;
        }
        int chargedTicks = Math.max(0, player.tickCount - startTick);
        if (!cancel && chargedTicks >= MOB_CHARGE_DURATION_TICKS) {
            explodeHeldMob(player, held);
        } else {
            GravityMobChargeStatePayload.send(player, false, 0, MOB_CHARGE_DURATION_TICKS);
        }
    }

    private static void syncMobCharge(ServerPlayer player) {
        Integer startTick = MOB_CHARGE_START_TICKS.get(player.getUUID());
        if (startTick != null && player.tickCount % 2 == 0) {
            int chargedTicks = Math.max(0, player.tickCount - startTick);
            HeldObject held = HELD_OBJECTS.get(player.getUUID());
            if (chargedTicks >= MOB_CHARGE_DURATION_TICKS && held != null) {
                explodeHeldMob(player, held);
                return;
            }
            GravityMobChargeStatePayload.send(player, true, chargedTicks, MOB_CHARGE_DURATION_TICKS);
            if (held != null && held.entity() instanceof LivingEntity mob && player.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.ENCHANT, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5,
                        mob.getZ(), 3, 0.22, 0.22, 0.22, 0.08);
            }
        }
    }

    private static void explodeHeldMob(ServerPlayer player, HeldObject held) {
        if (!(held.entity() instanceof LivingEntity mob) || mob.isRemoved()
                || !(player.level() instanceof ServerLevel level)) {
            endHolding(player);
            HELD_OBJECTS.remove(player.getUUID());
            return;
        }

        HELD_OBJECTS.remove(player.getUUID());
        MOB_CHARGE_START_TICKS.remove(player.getUUID());
        HOLD_DISTANCES.remove(player.getUUID());
        mob.setNoGravity(held.wasNoGravity());
        if (mob instanceof Mob heldMob) {
            heldMob.setNoAi(held.wasNoAi());
        }
        Vec3 origin = mob.position().add(0.0, mob.getBbHeight() * 0.5, 0.0);
        level.playSound(null, origin.x, origin.y, origin.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.9F, 1.15F);
        level.sendParticles(ParticleTypes.EXPLOSION, origin.x, origin.y, origin.z,
                1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.POOF, origin.x, origin.y, origin.z,
                18, 0.35, 0.4, 0.35, 0.12);
        level.sendParticles(ParticleTypes.ENCHANT, origin.x, origin.y, origin.z,
                36, 0.7, 0.7, 0.7, 0.2);
        mob.hurtServer(level, mob.damageSources().explosion(player, player),
                Math.max(100.0F, mob.getMaxHealth() * 4.0F));
        if (mob.isAlive()) {
            mob.kill(level);
        }

        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
                AABB.ofSize(origin, 1.0, 1.0, 1.0).inflate(3.5), entity -> entity != player && entity != mob)) {
            Vec3 away = target.position().subtract(origin);
            Vec3 horizontal = new Vec3(away.x, 0.0, away.z);
            if (horizontal.lengthSqr() < 1.0e-4) {
                horizontal = new Vec3(0.0, 0.0, 1.0);
            }
            horizontal = horizontal.normalize().scale(1.35);
            target.setDeltaMovement(horizontal.x, 0.55, horizontal.z);
            target.needsSync = true;
        }
        GravityHoldStatePayload.send(player, false, false, DEFAULT_HOLD_DISTANCE);
        GravityMobChargeStatePayload.send(player, false, 0, MOB_CHARGE_DURATION_TICKS);
    }

    private static void releaseBlockGroup(ServerPlayer player, HeldBlockGroup group, boolean throwObject) {
        Vec3 throwVelocity = throwObject
                ? player.getLookAngle().scale(THROW_SPEED).add(0.0, 0.35, 0.0)
                : Vec3.ZERO;
        for (HeldBlockPart part : group.parts) {
            FallingBlockEntity entity = part.entity();
            if (entity.isRemoved()) {
                continue;
            }
            entity.setNoGravity(false);
            entity.noPhysics = false;
            entity.dropItem = false;
            THROWN_BLOCKS.put(entity.getId(), part.state());
            entity.setDeltaMovement(throwVelocity);
            entity.fallDistance = 0.0F;
            entity.needsSync = true;
        }
        if (!group.parts.isEmpty()) {
            if (throwObject) {
                playTelekinesisSound(group.parts.get(0).entity(), SoundEvents.TRIDENT_THROW, 0.8F, 0.9F);
            } else {
                playTelekinesisSound(group.parts.get(0).entity(), SoundEvents.STONE_PLACE, 0.7F, 1.0F);
            }
        }
        if (throwObject && player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ENCHANT, group.center.x, group.center.y, group.center.z,
                    Math.min(64, group.parts.size() * 2), 0.9, 0.9, 0.9, 0.16);
        }
    }

    /** Launches a radial burst of nearby blocks without destroying their block states. */
    public static void triggerGravityBurst(ServerPlayer player) {
        if (!isEnabled(player)) {
            return;
        }
        int readyAt = BURST_COOLDOWNS.getOrDefault(player.getUUID(), 0);
        if (player.tickCount < readyAt) {
            player.sendOverlayMessage(Component.literal("Gravity Burst is recharging."));
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        boolean misfire = IchorAbilityExperience.attempt(player, IchorAbilityExperience.Ability.BURST);
        BURST_COOLDOWNS.put(player.getUUID(), player.tickCount + BURST_COOLDOWN_TICKS);
        IchorHudStatePayload.send(player);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.85F, 1.25F);

        if (HELD_OBJECTS.containsKey(player.getUUID()) || HELD_BLOCK_GROUPS.containsKey(player.getUUID())) {
            releaseHeldObject(player, true);
        }

        Vec3 origin = misfire
                ? player.position().add(0.0, 0.5, 0.0)
                : findBurstOrigin(player, level);
        level.sendParticles(ParticleTypes.EXPLOSION, origin.x, origin.y, origin.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.ENCHANT, origin.x, origin.y, origin.z, 48, 1.1, 0.8, 1.1, 0.24);

        List<BlockPos> candidates = new ArrayList<>();
        BlockPos center = BlockPos.containing(origin.x, origin.y, origin.z);
        for (int x = -2; x <= 2; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -2; z <= 2; z++) {
                    if (x * x + z * z <= 6) {
                        candidates.add(center.offset(x, y, z));
                    }
                }
            }
        }
        Collections.shuffle(candidates, new java.util.Random(level.getRandom().nextLong()));

        int launched = 0;
        for (BlockPos pos : candidates) {
            if (launched >= BURST_BLOCK_LIMIT) {
                break;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()
                    || state.getDestroySpeed(level, pos) < 0.0) {
                continue;
            }

            FallingBlockEntity block = FallingBlockEntity.fall(level, pos, state);
            block.dropItem = false;
            block.setHurtsEntities(0.45F, 3);
            THROWN_BLOCKS.put(block.getId(), block.getBlockState());

            double dx = pos.getX() + 0.5 - origin.x;
            double dz = pos.getZ() + 0.5 - origin.z;
            double horizontalLength = Math.hypot(dx, dz);
            if (horizontalLength < 1.0e-4) {
                double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
                dx = Math.cos(angle);
                dz = Math.sin(angle);
                horizontalLength = 1.0;
            }
            double speed = 1.15 + level.getRandom().nextDouble() * 0.9;
            double upward = 0.75 + level.getRandom().nextDouble() * 0.65;
            block.setDeltaMovement(dx / horizontalLength * speed, upward, dz / horizontalLength * speed);
            block.fallDistance = 0.0F;
            launched++;
        }

        for (LivingEntity target : level.getEntitiesOfClass(
                LivingEntity.class, AABB.ofSize(origin, 1.0, 1.0, 1.0).inflate(3.5),
                entity -> misfire || entity != player)) {
            Vec3 away = target.position().subtract(origin);
            Vec3 horizontal = new Vec3(away.x, 0.0, away.z);
            if (horizontal.lengthSqr() < 1.0e-4) {
                horizontal = new Vec3(0.0, 0.0, 1.0);
            }
            horizontal = horizontal.normalize().scale(1.6);
            target.setDeltaMovement(horizontal.x, 0.7, horizontal.z);
            target.setPos(target.getX(), target.getY(), target.getZ());
            target.needsSync = true;
        }

        player.sendOverlayMessage(Component.literal(misfire
                ? "Gravity Burst slipped and detonated beside you!"
                : "Gravity Burst!"));
    }

    private static Vec3 findBurstOrigin(ServerPlayer player, ServerLevel level) {
        Vec3 start = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        double range = 12.0;
        Vec3 end = start.add(look.scale(range));

        HitResult blockHit = player.pick(range, 0.0F, false);
        Vec3 burstOrigin = blockHit.getType() == HitResult.Type.MISS ? end : blockHit.getLocation();
        double nearestDistance = start.distanceTo(burstOrigin);
        AABB search = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        for (Entity candidate : level.getEntities(player, search,
                entity -> entity instanceof LivingEntity && entity.isPickable() && entity.isAlive())) {
            double alongRay = candidate.getBoundingBox().getCenter().subtract(start).dot(look);
            if (alongRay < 0.0 || alongRay >= nearestDistance) {
                continue;
            }
            Vec3 pointOnRay = start.add(look.scale(alongRay));
            if (candidate.getBoundingBox().inflate(0.35).contains(pointOnRay)) {
                nearestDistance = alongRay;
                burstOrigin = pointOnRay;
            }
        }
        return burstOrigin;
    }

    private static void playTelekinesisSound(Entity entity, net.minecraft.sounds.SoundEvent sound,
                                            float volume, float pitch) {
        entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), sound,
                SoundSource.PLAYERS, volume, pitch);
    }

    private static void playTelekinesisSound(Entity entity,
                                            net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound,
                                            float volume, float pitch) {
        entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), sound,
                SoundSource.PLAYERS, volume, pitch);
    }

    /** Places a thrown block when possible, and only drops it as an item if no valid site remains. */
    public static void onThrownBlockRemoved(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof FallingBlockEntity block)
                || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockState state = THROWN_BLOCKS.remove(block.getId());
        if (state == null) {
            return;
        }
        if (level.getBlockState(block.blockPosition()).equals(state)
                || level.getBlockState(block.blockPosition().below()).equals(state)) {
            return;
        }
        placeOrDropBlock(level, block.blockPosition(), state);
    }

    private static boolean tryPlaceBlock(Level level, BlockPos center, BlockState state, int radius) {
        if (level.getBlockState(center).equals(state)) {
            return true;
        }
        int[] yOffsets = {0, -1, 1, -2, 2};
        for (int ring = 0; ring <= radius; ring++) {
            for (int yOffset : yOffsets) {
                for (int x = -ring; x <= ring; x++) {
                    for (int z = -ring; z <= ring; z++) {
                        if (Math.max(Math.abs(x), Math.abs(z)) != ring) {
                            continue;
                        }
                        BlockPos pos = center.offset(x, yOffset, z);
                        if (!level.getBlockState(pos).isAir() || !state.canSurvive(level, pos)) {
                            continue;
                        }
                        if (level.setBlockAndUpdate(pos, state)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static void placeOrDropBlock(ServerLevel level, BlockPos center, BlockState state) {
        if (tryPlaceBlock(level, center, state, 2)) {
            return;
        }
        net.minecraft.world.item.ItemStack drop = state.getBlock().asItem().getDefaultInstance();
        if (!drop.isEmpty()) {
            ItemEntity item = new ItemEntity(level, center.getX() + 0.5, center.getY() + 0.2,
                    center.getZ() + 0.5, drop);
            level.addFreshEntity(item);
        }
    }

    public static void clearPlayerState(ServerPlayer player) {
        BURST_COOLDOWNS.remove(player.getUUID());
    }

    /** Breaks only ordinary surface blocks in a shallow 3x3 impact mark. */
    public static void makeImpactCrater(LivingEntity target) {
        Level level = target.level();
        BlockPos center = target.blockPosition().below();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                BlockPos pos = center.offset(x, 0, z);
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0 || level.getBlockEntity(pos) != null) {
                    continue;
                }
                level.destroyBlock(pos, true, target);
            }
        }
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED))) {
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
                serverPlayer.sendOverlayMessage(Component.literal("Ichor is permanently bound — press R to toggle."));
            }
            return InteractionResult.SUCCESS;
        }

        if (level.isClientSide()) {
            ConfirmIchorScreen.open(held);
        }
        return InteractionResult.SUCCESS;
    }
}
