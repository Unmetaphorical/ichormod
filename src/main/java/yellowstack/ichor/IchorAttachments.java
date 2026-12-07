package yellowstack.ichor;

import com.mojang.serialization.Codec;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class IchorAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Ichor.MODID);

    public static final Supplier<AttachmentType<ItemStack>> ICHOR_ITEM = ATTACHMENT_TYPES.register(
            "ichor_item",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC.fieldOf("item"))
                    .copyOnDeath()
                    .build()
    );

    public static final Supplier<AttachmentType<Boolean>> ICHOR_LOCKED = ATTACHMENT_TYPES.register(
            "ichor_locked",
            () -> AttachmentType.builder(() -> false)
                    .serialize(Codec.BOOL.fieldOf("locked"))
                    .copyOnDeath()
                    .build()
    );

    public static final Supplier<AttachmentType<Boolean>> ABILITY_ACTIVE = ATTACHMENT_TYPES.register(
            "ability_active",
            () -> AttachmentType.builder(() -> false)
                    .serialize(Codec.BOOL.fieldOf("active"))
                    .copyOnDeath()
                    .build()
    );

    public static final Supplier<AttachmentType<Integer>> GRAVITY_LEVEL = ATTACHMENT_TYPES.register(
            "gravity_level",
            () -> AttachmentType.builder(() -> 0)
                    .serialize(Codec.INT.fieldOf("gravity_level"))
                    .build()
    );

    public static final Supplier<AttachmentType<Integer>> GRAVITY_TARGET = ATTACHMENT_TYPES.register(
            "gravity_target",
            () -> AttachmentType.builder(() -> -1)
                    .build()
    );

    public static final Supplier<AttachmentType<Integer>> SWIFTNESS_EXPERIENCE = experience("swiftness_experience");
    public static final Supplier<AttachmentType<Integer>> TELEKINESIS_EXPERIENCE = experience("telekinesis_experience");
    public static final Supplier<AttachmentType<Integer>> WEIGHT_EXPERIENCE = experience("weight_experience");
    public static final Supplier<AttachmentType<Integer>> BURST_EXPERIENCE = experience("burst_experience");
    public static final Supplier<AttachmentType<Integer>> VELOCITY_EXPERIENCE = experience("velocity_experience");
    public static final Supplier<AttachmentType<Integer>> SELF_WEIGHT_TIMER = ATTACHMENT_TYPES.register(
            "self_weight_timer", () -> AttachmentType.builder(() -> 0)
                    .serialize(Codec.INT.fieldOf("ticks"))
                    .copyOnDeath()
                    .build());
    public static final Supplier<AttachmentType<Integer>> SELF_WEIGHT_PREVIOUS = ATTACHMENT_TYPES.register(
            "self_weight_previous", () -> AttachmentType.builder(() -> 0)
                    .serialize(Codec.INT.fieldOf("weight"))
                    .copyOnDeath()
                    .build());
    public static final Supplier<AttachmentType<Integer>> SWIFTNESS_SUPPRESSION_TICKS = ATTACHMENT_TYPES.register(
            "swiftness_suppression_ticks", () -> AttachmentType.builder(() -> 0)
                    .serialize(Codec.INT.fieldOf("ticks"))
                    .copyOnDeath()
                    .build());

    private static Supplier<AttachmentType<Integer>> experience(String name) {
        return ATTACHMENT_TYPES.register(name, () -> AttachmentType.builder(() -> 0)
                .serialize(Codec.INT.fieldOf("experience"))
                .copyOnDeath()
                .build());
    }

    private IchorAttachments() {
    }
}
