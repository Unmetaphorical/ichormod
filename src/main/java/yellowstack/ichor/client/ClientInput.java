package yellowstack.ichor.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
// I fucking hate my life

public final class ClientInput {
    private static boolean gravityAbilityActive;
    private static int gravityTargetId = -1;
    private static boolean hudHasIchor;
    private static boolean hudIchorActive;
    private static boolean hudGravityIchor;
    private static int hudBurstCooldownTicks;
    private static boolean telekinesisHolding;
    private static boolean telekinesisHoldingMob;
    private static double telekinesisDistance = 3.0;
    private static boolean mobChargeRequested;
    private static boolean mobChargeActive;
    private static int mobChargeTicks;
    private static int mobChargeDuration = 60;
    private static boolean suppressMobChargeUntilShiftRelease;
    private static boolean hudVelocityIchor;

    private ClientInput() {
    }

    public static boolean isJumpDown() {
        return Minecraft.getInstance().options.keyJump.isDown();
    }

    /** World-space direction from WASD input, independent of the player's current momentum. */
    public static Vec3 movementDirection(Player player) {
        var options = Minecraft.getInstance().options;
        double forward = (options.keyUp.isDown() ? 1.0 : 0.0) - (options.keyDown.isDown() ? 1.0 : 0.0);
        double strafe = (options.keyLeft.isDown() ? 1.0 : 0.0) - (options.keyRight.isDown() ? 1.0 : 0.0);
        double inputLength = Math.hypot(forward, strafe);
        if (inputLength < 1.0e-4) {
            return Vec3.ZERO;
        }

        forward /= inputLength;
        strafe /= inputLength;
        double yaw = Math.toRadians(player.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        return new Vec3(strafe * cos - forward * sin, 0.0, forward * cos + strafe * sin);
    }

    public static boolean isGravityAbilityActive() {
        return gravityAbilityActive;
    }

    public static int getGravityTarget() {
        return gravityTargetId;
    }

    public static void setGravityTarget(int entityId) {
        gravityTargetId = entityId;
    }

    public static void setGravityState(boolean active, int entityId) {
        gravityAbilityActive = active;
        gravityTargetId = active ? entityId : -1;
    }

    public static boolean hasHudIchor() {
        return hudHasIchor;
    }

    public static boolean isHudIchorActive() {
        return hudIchorActive;
    }

    public static boolean isHudGravityIchor() {
        return hudGravityIchor;
    }

    public static void setHudIchorState(boolean hasIchor, boolean active, boolean gravityIchor) {
        hudHasIchor = hasIchor;
        hudIchorActive = hasIchor && active;
        hudGravityIchor = hasIchor && gravityIchor;
    }

    public static int getHudBurstCooldownTicks() {
        return hudBurstCooldownTicks;
    }

    public static void setHudBurstCooldownTicks(int ticks) {
        hudBurstCooldownTicks = Math.max(0, ticks);
    }

    public static void tickHudCooldown() {
        if (hudBurstCooldownTicks > 0) {
            hudBurstCooldownTicks--;
        }
    }

    public static boolean isTelekinesisHolding() {
        return telekinesisHolding;
    }

    public static double getTelekinesisDistance() {
        return telekinesisDistance;
    }

    public static void setTelekinesisHoldState(boolean holding, boolean holdingMob, double distance) {
        telekinesisHolding = holding;
        telekinesisHoldingMob = holding && holdingMob;
        telekinesisDistance = Math.max(1.5, Math.min(8.0, distance));
        if (!telekinesisHoldingMob) {
            mobChargeRequested = false;
            setMobChargeState(false, 0, mobChargeDuration);
        }
    }

    public static boolean isTelekinesisHoldingMob() {
        return telekinesisHoldingMob;
    }

    public static boolean isMobChargeRequested() {
        return mobChargeRequested;
    }

    public static void setMobChargeRequested(boolean requested) {
        mobChargeRequested = requested;
    }

    public static boolean isMobChargeActive() {
        return mobChargeActive;
    }

    public static int getMobChargeTicks() {
        return mobChargeTicks;
    }

    public static int getMobChargeDuration() {
        return mobChargeDuration;
    }

    public static void setMobChargeState(boolean charging, int ticks, int duration) {
        mobChargeActive = charging;
        mobChargeDuration = Math.max(1, duration);
        mobChargeTicks = charging ? Math.max(0, Math.min(ticks, mobChargeDuration)) : 0;
        if (!charging) {
            mobChargeRequested = false;
        }
    }

    public static void tickMobCharge() {
        if (mobChargeActive && mobChargeTicks < mobChargeDuration) {
            mobChargeTicks++;
        }
    }

    public static boolean isMobChargeSuppressed() {
        return suppressMobChargeUntilShiftRelease;
    }

    public static void suppressMobChargeUntilShiftRelease() {
        suppressMobChargeUntilShiftRelease = true;
    }

    public static void clearMobChargeSuppression() {
        suppressMobChargeUntilShiftRelease = false;
    }

    public static boolean isVelocityAbilityActive() {
        return hudHasIchor && hudIchorActive && hudVelocityIchor;
    }

    public static boolean isHudVelocityIchor() {
        return hudVelocityIchor;
    }

    public static void setHudIchorState(boolean hasIchor, boolean active, boolean gravityIchor,
                                        boolean velocityIchor) {
        setHudIchorState(hasIchor, active, gravityIchor);
        hudVelocityIchor = hasIchor && velocityIchor;
    }
}
