package yellowstack.ichor;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import yellowstack.ichor.client.ConfirmIchorScreen;

public class Ichorofswiftness extends Item {
    public static final Identifier SPEED_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(Ichor.MODID, "ichor_of_swiftness");
    // The attribute drives acceleration; the controller below caps the resulting momentum.
    public static final double SPEED_BONUS = 2.0;
    public static final double WATER_SKIM_MIN_SPEED = 1.4;
    public static final double WATER_MAX_HORIZONTAL_SPEED = 1.8;
    public static final double WATER_JUMP_HORIZONTAL_BOOST = 1.05;
    public static final double ACTIVE_MOVE_THRESHOLD = 0.04;
    public static final double MAX_HORIZONTAL_SPEED = 3.2;

    /** Per-player client movement state for the single swiftness controller. */
    public static final class MovementState {
        private boolean wasOnGround;
        private boolean wasSkimming;
        private int waterJumpGrace;
        private double heldMomentum;
    }

    public Ichorofswiftness(Properties properties) {
        super(properties);
    }

    /** True when the player has the ichor bound AND toggled on. Needs the attachments synced to the client. */
    public static boolean isEnabled(Player player) {
        return Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED))
                && Boolean.TRUE.equals(player.getData(IchorAttachments.ABILITY_ACTIVE))
                && player.getData(IchorAttachments.ICHOR_ITEM).getItem() instanceof Ichorofswiftness;
    }

    public static void applySpeed(Player player) {
        if (player.getData(IchorAttachments.SWIFTNESS_SUPPRESSION_TICKS) > 0) {
            removeSpeed(player);
            return;
        }
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) {
            return;
        }
        AttributeModifier existing = attr.getModifier(SPEED_MODIFIER_ID);
        if (existing != null && Double.compare(existing.amount(), SPEED_BONUS) == 0) {
            return;
        }
        if (existing != null) {
            attr.removeModifier(SPEED_MODIFIER_ID);
        }
        attr.addTransientModifier(new AttributeModifier(
                SPEED_MODIFIER_ID,
                SPEED_BONUS,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        ));
    }

    public static void removeSpeed(Player player) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null && attr.getModifier(SPEED_MODIFIER_ID) != null) {
            attr.removeModifier(SPEED_MODIFIER_ID);
        }
    }

    public static boolean hasSpeedActive(Player player) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return attr != null && attr.getModifier(SPEED_MODIFIER_ID) != null;
    }

    public static double getHorizontalSpeed(Player player) {
        Vec3 motion = player.getDeltaMovement();
        return Math.hypot(motion.x, motion.z);
    }

    /**
     * How far the player actually moved horizontally last tick. Called from the Pre tick event, xo/zo still
     * hold last tick's start position. deltaMovement is NOT a good measure of ground speed: vanilla multiplies
     * it by ground friction (~0.546) after moving, so it reads roughly half the real speed.
     */
    public static double getDisplacementSpeed(Player player) {
        return Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
    }

    public static double captureTakeoffSpeed(Player player) {
        double speed = Math.max(getDisplacementSpeed(player), getHorizontalSpeed(player));
        return Math.min(speed, MAX_HORIZONTAL_SPEED);
    }

    private static double getWaterJumpLaunchSpeed(Player player) {
        double base = Math.max(
                Math.max(getDisplacementSpeed(player), getHorizontalSpeed(player)),
                WATER_SKIM_MIN_SPEED);
        return Math.min(base * WATER_JUMP_HORIZONTAL_BOOST, WATER_MAX_HORIZONTAL_SPEED);
    }

    /** CLIENT ONLY: the client is authoritative for player movement, so no packets are needed. */
    private static void maintainMomentum(Player player, double targetSpeed, Vec3 inputDirection) {
        if (targetSpeed <= 1.0e-4) {
            return;
        }
        Vec3 motion = player.getDeltaMovement();
        double currentSpeed = Math.hypot(motion.x, motion.z);
        if (currentSpeed <= 1.0e-4) {
            if (inputDirection.lengthSqr() > 1.0e-4) {
                player.setDeltaMovement(inputDirection.x * targetSpeed, motion.y, inputDirection.z * targetSpeed);
            }
            return;
        }

        double clampedTarget = Math.min(targetSpeed, MAX_HORIZONTAL_SPEED);
        if (currentSpeed < clampedTarget) {
            double scale = clampedTarget / currentSpeed;
            player.setDeltaMovement(motion.x * scale, motion.y, motion.z * scale);
        }
    }

    /** CLIENT ONLY. Applies ground, air, and water movement rules from one place. */
    public static void tickMovement(Player player, MovementState state, boolean jumpDown, Vec3 inputDirection) {
        boolean onGround = player.onGround();
        boolean wasOnGround = state.wasOnGround;
        boolean wasSkimming = state.wasSkimming;
        state.wasOnGround = onGround;

        if (player.isShiftKeyDown()) {
            state.heldMomentum = 0.0;
            state.waterJumpGrace = 0;
        }

        if (state.waterJumpGrace > 0) {
            state.waterJumpGrace--;
        } else if (jumpDown && canWaterJump(player)) {
            // Give one small launch impulse, then let vanilla air steering take over.
            doWaterJump(player, inputDirection);
            state.heldMomentum = 0.0;
            state.wasSkimming = false;
            state.waterJumpGrace = 5;
            return;
        }

        boolean skimming = state.waterJumpGrace == 0 && runOnWater(player);
        if (skimming) {
            if (!wasSkimming) {
                state.heldMomentum = Math.min(
                        Math.max(getDisplacementSpeed(player), getHorizontalSpeed(player)),
                        WATER_MAX_HORIZONTAL_SPEED
                );
                state.heldMomentum = Math.max(state.heldMomentum, WATER_SKIM_MIN_SPEED);
            }
            maintainMomentum(player, state.heldMomentum, inputDirection);
            steerMomentum(player, inputDirection);
            limitHorizontalVelocity(player, WATER_MAX_HORIZONTAL_SPEED);

            if (isSettledOnSurface(player)) {
                state.heldMomentum = Math.min(getHorizontalSpeed(player), WATER_MAX_HORIZONTAL_SPEED);
            }
        } else {
            if (wasSkimming) {
                state.heldMomentum = 0.0;
            }

            if (onGround) {
                state.heldMomentum = 0.0;
            } else if (wasOnGround && player.getDeltaMovement().y > 0.05) {
                state.heldMomentum = captureTakeoffSpeed(player);
            }

            // Keep takeoff momentum through the jump; input still steers its direction.
            maintainMomentum(player, state.heldMomentum, inputDirection);
            steerMomentum(player, inputDirection);
            limitHorizontalVelocity(player, MAX_HORIZONTAL_SPEED);
        }

        state.wasSkimming = skimming;
    }

    private static void limitHorizontalVelocity(Player player, double maxSpeed) {
        Vec3 motion = player.getDeltaMovement();
        double speed = Math.hypot(motion.x, motion.z);
        if (speed > maxSpeed) {
            double scale = maxSpeed / speed;
            player.setDeltaMovement(motion.x * scale, motion.y, motion.z * scale);
        }
    }

    /** Turn gradually toward input without cancelling the player's carried speed. */
    private static void steerMomentum(Player player, Vec3 inputDirection) {
        if (inputDirection.lengthSqr() < 1.0e-4) {
            return;
        }
        Vec3 motion = player.getDeltaMovement();
        double speed = Math.hypot(motion.x, motion.z);
        if (speed < 1.0e-4) {
            return;
        }

        Vec3 currentDirection = new Vec3(motion.x / speed, 0.0, motion.z / speed);
        Vec3 turnedDirection = currentDirection.scale(0.72).add(inputDirection.scale(0.28));
        if (turnedDirection.lengthSqr() < 1.0e-4) {
            turnedDirection = inputDirection;
        } else {
            turnedDirection = turnedDirection.normalize();
        }
        player.setDeltaMovement(turnedDirection.x * speed, motion.y, turnedDirection.z * speed);
    }

    /** Safe on both sides: only reads block/fluid state and the player's position. */
    public static BlockPos findWaterSurfacePos(Level level, Player player) {
        BlockPos feet = BlockPos.containing(player.getX(), player.getY(), player.getZ());
        BlockPos below = feet.below();
        BlockPos twoBelow = below.below();

        if (level.getFluidState(feet).is(Fluids.WATER)) {
            return feet;
        }
        if (level.getFluidState(below).is(Fluids.WATER)) {
            return below;
        }
        if (level.getFluidState(twoBelow).is(Fluids.WATER) && player.getY() - twoBelow.getY() <= 1.1) {
            return twoBelow;
        }
        return null;
    }

    public static boolean isOverWater(Player player) {
        return !player.onGround() && findWaterSurfacePos(player.level(), player) != null;
    }

    private static boolean hasSolidShoreAhead(Level level, Player player, Vec3 motion) {
        double horiz = Math.hypot(motion.x, motion.z);
        double dirX = horiz > 1.0e-4 ? motion.x / horiz : player.getLookAngle().x;
        double dirZ = horiz > 1.0e-4 ? motion.z / horiz : player.getLookAngle().z;
        double len = Math.hypot(dirX, dirZ);
        if (len <= 1.0e-4) {
            return false;
        }
        dirX /= len;
        dirZ /= len;

        BlockPos aheadFoot = BlockPos.containing(
                player.getX() + dirX * 0.65,
                player.getY() + 0.05,
                player.getZ() + dirZ * 0.65
        );
        BlockPos aheadStep = aheadFoot.above();
        BlockState footState = level.getBlockState(aheadFoot);
        BlockState stepState = level.getBlockState(aheadStep);

        boolean footSolid = !level.getFluidState(aheadFoot).is(Fluids.WATER)
                && !footState.getCollisionShape(level, aheadFoot).isEmpty();
        boolean stepBlocked = !stepState.getCollisionShape(level, aheadStep).isEmpty();

        return footSolid && !stepBlocked;
    }

    /** Vertical distance from the player's feet up to the water surface, or NaN if no water nearby. */
    private static double surfaceDy(Player player) {
        Level level = player.level();
        BlockPos waterPos = findWaterSurfacePos(level, player);
        if (waterPos == null) {
            return Double.NaN;
        }
        double surfaceY = waterPos.getY() + level.getFluidState(waterPos).getHeight(level, waterPos);
        return surfaceY - player.getY();
    }

    /** CLIENT ONLY. True when the player is at the water surface and able to launch off it. */
    public static boolean canWaterJump(Player player) {
        if (player.onGround() || player.isShiftKeyDown() || player.isUnderWater()) {
            return false;
        }
        double dy = surfaceDy(player);
        if (Double.isNaN(dy) || Math.abs(dy) > 0.4) {
            return false;
        }
        boolean moving = getHorizontalSpeed(player) > ACTIVE_MOVE_THRESHOLD || player.isSprinting();
        return moving && player.getDeltaMovement().y <= 0.1;
    }

    /** CLIENT ONLY. Launches the player off the water with a normal jump and a horizontal boost. */
    public static void doWaterJump(Player player, Vec3 inputDirection) {
        Vec3 motion = player.getDeltaMovement();
        double jumpY = Math.max(0.42, player.getAttributeValue(Attributes.JUMP_STRENGTH));
        double horiz = Math.hypot(motion.x, motion.z);
        double x = motion.x;
        double z = motion.z;
        double target = getWaterJumpLaunchSpeed(player);
        if (horiz > 1.0e-4) {
            double scale = target / horiz;
            x *= scale;
            z *= scale;
        } else {
            if (inputDirection.lengthSqr() > 1.0e-4) {
                x = inputDirection.x * target;
                z = inputDirection.z * target;
            } else {
                Vec3 look = player.getLookAngle();
                double lookLen = Math.hypot(look.x, look.z);
                if (lookLen > 1.0e-4) {
                    x = look.x / lookLen * target;
                    z = look.z / lookLen * target;
                }
            }
        }
        player.setDeltaMovement(x, jumpY, z);
        player.fallDistance = 0.0F;
    }

    /** CLIENT ONLY. True when the player has come back down to rest on the surface (landing after a jump). */
    public static boolean isSettledOnSurface(Player player) {
        double dy = surfaceDy(player);
        return !Double.isNaN(dy) && Math.abs(dy) <= 0.15 && player.getDeltaMovement().y <= 0.02;
    }

    /** CLIENT ONLY. Returns true while the player is skimming the water surface. */
    public static boolean runOnWater(Player player) {
        if (player.onGround()) {
            return false;
        }

        Level level = player.level();
        BlockPos waterPos = findWaterSurfacePos(level, player);
        if (waterPos == null) {
            return false;
        }

        FluidState fluid = level.getFluidState(waterPos);
        double surfaceY = waterPos.getY() + fluid.getHeight(level, waterPos);
        Vec3 motion = player.getDeltaMovement();
        double currentHoriz = Math.hypot(motion.x, motion.z);

        if (player.isShiftKeyDown()) {
            double sinkY = Math.min(motion.y, -0.18);
            player.setDeltaMovement(motion.x * 0.45, sinkY, motion.z * 0.45);
            return false;
        }

        boolean moving = currentHoriz > ACTIVE_MOVE_THRESHOLD || player.isSprinting();
        if (player.isUnderWater() || !moving || hasSolidShoreAhead(level, player, motion)) {
            return false;
        }

        boolean changed = false;
        double dy = surfaceY - player.getY();
        double nextY = motion.y;
        if (motion.y <= 0.02) {
            if (dy > 0.02) {
                double liftY = Math.max(motion.y, Math.min(0.24, dy * 0.6));
                if (Math.abs(liftY - nextY) > 1.0e-4) {
                    nextY = liftY;
                    changed = true;
                }
            } else if (Math.abs(dy) <= 0.1 && motion.y < 0.0) {
                nextY = 0.0;
                changed = true;
            }
        }

        double nextX = motion.x;
        double nextZ = motion.z;

        double cappedHoriz = Math.hypot(nextX, nextZ);
        if (cappedHoriz > WATER_MAX_HORIZONTAL_SPEED) {
            double capScale = WATER_MAX_HORIZONTAL_SPEED / cappedHoriz;
            nextX *= capScale;
            nextZ *= capScale;
            changed = true;
        }

        if (changed) {
            player.setDeltaMovement(nextX, nextY, nextZ);
        }
        player.fallDistance = 0.0F;

        return true;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED))) {
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
                serverPlayer.sendOverlayMessage(
                        Component.literal("Ichor is permanently bound — press R to toggle.")
                );
            }
            return InteractionResult.SUCCESS;
        }

        if (level.isClientSide()) {
            ConfirmIchorScreen.open(held);
        }
        return InteractionResult.SUCCESS;
    }
}
