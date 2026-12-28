package com.goodcontent.watercollection.mixin;

import com.goodcontent.watercollection.BeverageEffectCadence;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class BeverageEffectRemovalMixin {
    // Expiration, removeEffect, removeAllEffects and Forge cures notify here only after admission.
    @Inject(method = "onEffectRemoved", at = @At("HEAD"))
    private void drinks$removed(MobEffectInstance effect, CallbackInfo ci) {
        BeverageEffectCadence.ended((LivingEntity) (Object) this, effect.getEffect());
    }
}
