package yellowstack.ichor.mixin;

import net.minecraft.world.entity.item.FallingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FallingBlockEntity.class)
public abstract class FallingBlockEntityMixin {
    @Shadow public int time;

    @Inject(method = "tick", at = @At("HEAD"))
    private void ichor$resetUpdateDelay(CallbackInfo ci) {
        this.time = 0;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void ichor$forceRenderAndPhysicsUpdate(CallbackInfo ci) {
        FallingBlockEntity self = (FallingBlockEntity) (Object) this;
        if (!self.level().isClientSide()) {
            self.setPos(self.getX(), self.getY(), self.getZ());
            self.setDeltaMovement(self.getDeltaMovement());
            self.needsSync = true;
        }
    }
}
