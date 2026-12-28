package com.goodcontent.watercollection.mixin;

import com.goodcontent.watercollection.NativeCupIntake;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;

/** Native Finish callbacks, including integration providers, share exactly one payment scope. */
@Mixin(value = ForgeEventFactory.class, remap = false)
public abstract class FoodFinishDispatchMixin {
    @WrapMethod(method = "onItemUseFinish", remap = false)
    private static ItemStack water$dispatch(LivingEntity entity, ItemStack original, int duration, ItemStack result,
                                           Operation<ItemStack> nativeFinish) {
        return NativeCupIntake.dispatchFinish(entity, original, result, () -> nativeFinish.call(entity, original, duration, result));
    }
}
