package yellowstack.ichor;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import yellowstack.ichor.client.ConfirmIchorScreen;
import yellowstack.ichor.network.VelocityActionPayload;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Ichorofvelocity extends Item {
    public static final Identifier SPRINT_SUPPRESSION_ID =
            Identifier.fromNamespaceAndPath(Ichor.MODID, "velocity_sprint_suppression");
    public static final int SPRINT_SUPPRESSION_DURATION = 20 * 10;
    private static final int MAX_CAUGHT_OBJECTS = 4;
    private static final double CATCH_RANGE = 7.0;
    private static final double HOLD_DISTANCE = 2.5;

    private record CaughtObject(Entity entity, Entity offender, Vec3 originalVelocity,
                                boolean wasNoGravity, boolean wasNoPhysics, boolean wasNoAi) {}

    private static final Map<UUID, List<CaughtObject>> CAUGHT_OBJECTS = new HashMap<>();
    private static final Set<Integer> CAUGHT_ENTITY_IDS = new HashSet<>();

    public Ichorofvelocity(Properties properties) {
        super(properties);
    }

    public static boolean isEnabled(Player player) {
        return Boolean.TRUE.equals(player.getData(IchorAttachments.ICHOR_LOCKED))
                && Boolean.TRUE.equals(player.getData(IchorAttachments.ABILITY_ACTIVE))
                && player.getData(IchorAttachments.ICHOR_ITEM).getItem() instanceof Ichorofvelocity;
    }

    public static void tick(ServerPlayer player) {
        if (!isEnabled(player) || !(player.level() instanceof ServerLevel level)) {
            releaseCaughtObjects(player, false);
            return;
        }

        List<CaughtObject> caught = CAUGHT_OBJECTS.computeIfAbsent(player.getUUID(), ignored -> new ArrayList<>());
        caught.removeIf(object -> {
            boolean gone = object.entity().isRemoved() || object.entity().level() != player.level();
            if (gone) {
                CAUGHT_ENTITY_IDS.remove(object.entity().getId());
            }
            return gone;
        });

        if (caught.size() < MAX_CAUGHT_OBJECTS) {
            AABB area = player.getBoundingBox().inflate(CATCH_RANGE);
            for (Entity incoming : level.getEntities(player, area,
                    entity -> entity != player && !CAUGHT_ENTITY_IDS.contains(entity.getId())
                            && isIncoming(player, entity))) {
                Entity offender = incoming instanceof Projectile projectile ? projectile.getOwner() : null;
                catchEntity(player, incoming, offender);
                if (caught.size() >= MAX_CAUGHT_OBJECTS) break;
            }
        }

        if (caught.isEmpty()) {
            CAUGHT_OBJECTS.remove(player.getUUID());
            return;
        }

        Vec3 holdPoint = player.getEyePosition().add(player.getLookAngle().scale(HOLD_DISTANCE));
        Vec3 side = player.getLookAngle().cross(new Vec3(0.0, 1.0, 0.0));
        if (side.lengthSqr() < 1.0e-4) side = new Vec3(1.0, 0.0, 0.0);
        else side = side.normalize();
        for (int i = 0; i < caught.size(); i++) {
            Entity entity = caught.get(i).entity();
            Vec3 target = holdPoint.add(side.scale((i - (caught.size() - 1) * 0.5) * 0.55));
            entity.setPos(entity.position().lerp(target, 0.34));
            entity.setDeltaMovement(Vec3.ZERO);
            entity.fallDistance = 0.0F;
            entity.needsSync = true;
            if (player.tickCount % 4 == 0) {
                level.sendParticles(ParticleTypes.ENCHANT, entity.getX(), entity.getY() + entity.getBbHeight() * 0.5,
                        entity.getZ(), 3, 0.16, 0.16, 0.16, 0.04);
            }
        }
    }

    private static boolean isIncoming(ServerPlayer player, Entity projectile) {
        Vec3 velocity = projectile.getDeltaMovement();
        Vec3 toPlayer = player.getBoundingBox().getCenter().subtract(projectile.position());
        return velocity.lengthSqr() > 0.04 && toPlayer.lengthSqr() < CATCH_RANGE * CATCH_RANGE
                && velocity.normalize().dot(toPlayer.normalize()) > 0.72;
    }

    private static void catchEntity(ServerPlayer player, Entity entity, Entity offender) {
        CaughtObject caught = new CaughtObject(entity, offender, entity.getDeltaMovement(),
                entity.isNoGravity(), entity.noPhysics, entity instanceof Mob mob && mob.isNoAi());
        CAUGHT_OBJECTS.computeIfAbsent(player.getUUID(), ignored -> new ArrayList<>()).add(caught);
        CAUGHT_ENTITY_IDS.add(entity.getId());
        entity.setNoGravity(true);
        if (!(entity instanceof ServerPlayer)) {
            entity.noPhysics = true;
        }
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
        }
        // The first slow tick gives the incoming object a visible deceleration before it settles.
        entity.setDeltaMovement(entity.getDeltaMovement().scale(0.18));
        entity.fallDistance = 0.0F;
        entity.needsSync = true;
        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 1.7F);
        }
        IchorAbilityExperience.gain(player, IchorAbilityExperience.Ability.VELOCITY, 1);
    }

    public static void handleAction(ServerPlayer player, int action, int targetId) {
        if (!isEnabled(player)) return;
        if (action == VelocityActionPayload.RETURN_OBJECTS) {
            releaseCaughtObjects(player, true);
            return;
        }
        if (action == VelocityActionPayload.SAVE_OBJECTS) {
            releaseCaughtObjects(player, false);
            return;
        }
        if (action != VelocityActionPayload.SUPPRESS_PLAYER || !(player.level() instanceof ServerLevel level)) return;

        Entity entity = level.getEntity(targetId);
        if (!(entity instanceof ServerPlayer target) || target == player || !target.isAlive()
                || player.distanceToSqr(target) > 16.0 * 16.0 || !player.hasLineOfSight(target)) {
            return;
        }
        target.setData(IchorAttachments.SWIFTNESS_SUPPRESSION_TICKS, SPRINT_SUPPRESSION_DURATION);
        target.setSprinting(false);
        Ichorofswiftness.removeSpeed(target);
        IchorAbilityExperience.gain(player, IchorAbilityExperience.Ability.VELOCITY, 1);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.8F, 0.7F);
        player.sendOverlayMessage(Component.literal("You suppressed " + target.getName().getString()
                + "'s speed for 10 seconds."));
        target.sendOverlayMessage(Component.literal("Your sprint and Swiftness are suppressed for 10 seconds."));
    }

    public static void releaseCaughtObjects(ServerPlayer player, boolean returnToOffender) {
        List<CaughtObject> caught = CAUGHT_OBJECTS.remove(player.getUUID());
        if (caught == null || caught.isEmpty()) return;
        for (CaughtObject object : caught) {
            Entity entity = object.entity();
            CAUGHT_ENTITY_IDS.remove(entity.getId());
            if (entity.isRemoved()) continue;
            entity.setNoGravity(object.wasNoGravity());
            entity.noPhysics = object.wasNoPhysics();
            if (entity instanceof Mob mob) mob.setNoAi(object.wasNoAi());

            if (!returnToOffender) {
                entity.setDeltaMovement(Vec3.ZERO);
            } else {
                Vec3 direction = object.originalVelocity().scale(-1.0);
                Entity offender = object.offender();
                if (entity instanceof Projectile && offender != null && offender.isAlive()
                        && offender.level() == player.level()) {
                    direction = offender.position().subtract(entity.position());
                }
                if (direction.lengthSqr() < 1.0e-4) direction = player.getLookAngle();
                if (direction.lengthSqr() < 1.0e-4) direction = new Vec3(0.0, 0.0, 1.0);
                direction = direction.normalize();
                if (entity instanceof Projectile) {
                    double speed = entity instanceof AbstractArrow ? 3.2 : 2.8;
                    entity.setDeltaMovement(direction.scale(speed));
                } else {
                    // Reverse the caught object's travel, then give living targets a clear upward
                    // launch so a caught falling player or mob is sent safely back into the air.
                    double speed = entity instanceof ServerPlayer ? 1.8 : 2.2;
                    Vec3 horizontal = new Vec3(direction.x, 0.0, direction.z);
                    if (horizontal.lengthSqr() > 1.0e-4) {
                        horizontal = horizontal.normalize().scale(speed);
                    }
                    double lift = Math.max(1.15, Math.min(2.4, direction.y * speed));
                    entity.setDeltaMovement(horizontal.x, lift, horizontal.z);
                }
            }
            entity.fallDistance = 0.0F;
            entity.needsSync = true;
            if (returnToOffender && entity instanceof Projectile projectile) projectile.setOwner(player);
        }
        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.8F, 1.3F);
            level.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 1.0, player.getZ(),
                    Math.min(32, caught.size() * 8), 0.5, 0.6, 0.5, 0.1);
        }
        if (returnToOffender) {
            IchorAbilityExperience.gain(player, IchorAbilityExperience.Ability.VELOCITY, 1);
        }
        player.sendOverlayMessage(Component.literal(returnToOffender
                ? "You launched " + caught.size() + " caught object(s) back into their path."
                : "You safely released " + caught.size() + " caught object(s)."));
    }

    public static boolean tickSprintSuppression(ServerPlayer player) {
        int remaining = player.getData(IchorAttachments.SWIFTNESS_SUPPRESSION_TICKS);
        if (remaining <= 0) return false;
        remaining--;
        player.setData(IchorAttachments.SWIFTNESS_SUPPRESSION_TICKS, remaining);
        player.setSprinting(false);
        Ichorofswiftness.removeSpeed(player);
        return remaining > 0;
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
        if (level.isClientSide()) ConfirmIchorScreen.open(held);
        return InteractionResult.SUCCESS;
    }
}
