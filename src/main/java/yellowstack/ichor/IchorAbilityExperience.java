package yellowstack.ichor;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.attachment.AttachmentType;

import java.util.function.Supplier;

public final class IchorAbilityExperience {
    public static final int MAX_EXPERIENCE = 100;

    public enum Ability {
        SWIFTNESS(IchorAttachments.SWIFTNESS_EXPERIENCE),
        TELEKINESIS(IchorAttachments.TELEKINESIS_EXPERIENCE),
        WEIGHT(IchorAttachments.WEIGHT_EXPERIENCE),
        BURST(IchorAttachments.BURST_EXPERIENCE),
        VELOCITY(IchorAttachments.VELOCITY_EXPERIENCE);

        private final Supplier<AttachmentType<Integer>> attachment;

        Ability(Supplier<AttachmentType<Integer>> attachment) {
            this.attachment = attachment;
        }
    }

    private IchorAbilityExperience() {
    }

    public static int get(ServerPlayer player, Ability ability) {
        return player.getData(ability.attachment);
    }

    public static double failureChance(ServerPlayer player, Ability ability) {
        return Math.max(0.02, 0.25 - get(player, ability) * 0.0023);
    }

    /** Rolls using current control, then records practice whether the attempt succeeds or fails. */
    public static boolean attempt(ServerPlayer player, Ability ability) {
        boolean failed = player.getRandom().nextDouble() < failureChance(player, ability);
        gain(player, ability, 1);
        return failed;
    }

    public static void gain(ServerPlayer player, Ability ability, int amount) {
        if (amount <= 0) {
            return;
        }
        int oldValue = get(player, ability);
        int newValue = Math.min(MAX_EXPERIENCE, oldValue + amount);
        if (newValue != oldValue) {
            player.setData(ability.attachment, newValue);
        }
    }
}
