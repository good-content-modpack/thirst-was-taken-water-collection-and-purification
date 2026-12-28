package com.goodcontent.watercollection.mixin;

import com.goodcontent.watercollection.BeverageEffectCadence;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only explicitly managed beverage periodic effects change scheduling; native effects otherwise remain native. */
@Mixin(MobEffectInstance.class)
public abstract class BeverageEffectCadenceMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffect;isDurationEffectTick(II)Z"))
    private boolean drinks$phase(MobEffect effect, int duration, int amplifier, LivingEntity entity, Runnable changed) {
        return BeverageEffectCadence.shouldTick(entity, effect, duration, amplifier);
    }

}
