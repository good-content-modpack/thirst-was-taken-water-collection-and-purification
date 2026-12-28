package com.goodcontent.watercollection;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.FakePlayer;
import java.util.function.Supplier;

/** Scoped native item finish; neither forges Forge Finish nor changes KC effects/containers. */
public final class NativeCupIntake {
    private NativeCupIntake() {}
    private record Pending(ServerPlayer player, ItemStack original, long gameTime, FoodFinishScope.CupOutcome outcome) {}
    private static final ThreadLocal<Pending> PENDING = new ThreadLocal<>();

    static void discardPendingFinish() { PENDING.remove(); }

    public static ItemStack dispatchFinish(LivingEntity actor, ItemStack finished, ItemStack result,
                                           Supplier<ItemStack> nativeFinishEvent) {
        Pending pending = PENDING.get();
        PENDING.remove();
        var outcome = pending != null && pending.player() == actor && pending.gameTime() == actor.level().getGameTime()
                && ItemStack.isSameItemSameTags(pending.original(), finished)
                ? pending.outcome() : FoodFinishScope.CupOutcome.NATIVE;
        ItemStack used = actor.getUseItem();
        boolean paid = actor instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator()
                && actor.isUsingItem() && actor.getItemInHand(actor.getUsedItemHand()) == used
                && FoodFinishScope.observedDebit(finished.getCount(), used.getCount(), result.getCount(),
                        !result.isEmpty() && ItemStack.isSameItem(finished, result));
        return FoodFinishScope.dispatch(actor, finished, outcome, paid, nativeFinishEvent);
    }

    public static boolean suppressNativeHydration(LivingEntity actor, ItemStack finished) {
        return FoodFinishScope.cup(actor, finished).suppressThirst();
    }

    public static boolean suppressNativeNutrition(ItemStack finished) {
        return FoodFinishScope.cup(null, finished).suppressNutrition();
    }

    public static ItemStack finish(ItemStack stack, Level level, LivingEntity actor, Supplier<ItemStack> nativeFinish) {
        if (level.isClientSide || !NativeDrinkFacts.isCup(stack)) return nativeFinish.get();
        // Forge still posts Finish after an unchanged return. The native Thirst
        // and typed completion adapters also reject invalid claims at that seam.
        PENDING.remove();
        var inspection = NativeDrinkFacts.inspect(stack);
        if (inspection.invalid()) return stack;
        var receipt = inspection.receipt();
        if (receipt.isEmpty() || !(actor instanceof ServerPlayer player)
                || player instanceof FakePlayer || player.connection == null || !player.server.isSameThread()
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player
                || player.isCreative() || player.isSpectator()) return nativeFinish.get();
        var facts = receipt.get();
        var hydration = facts.hydration();
        boolean managed = facts.complete() || hydration.isPresent();
        if (!managed) return nativeFinish.get();
        ItemStack original;
        BeverageServing nutrition;
        try {
            NativeDrinkFacts.validateStack(stack);
            original = stack.copyWithCount(1);
            if (!NativeCupAdmission.nativeUseAllowed(true, BeverageServing.allowed(player)))
                return refuse(player, level, stack);
            nutrition = facts.complete() ? BeverageServing.purchaseNative(player, stack, facts) : null;
        } catch (RuntimeException invalid) {
            NativeDrinkProduction.unsupported("cup prepayment", invalid);
            return refuse(player, level, stack);
        }
        int count = stack.getCount();
        ItemStack nativeResult = nativeFinish.get();
        if (stack.getCount() == count - 1 && count >= 1) {
            // A native stack of one can return an empty cup in another ItemStack;
            // the observed original shrink is the payment, not the returned container.
            boolean hydrated = hydration.isPresent() && CompletedFoodHydration.completeNativeCup(player, hydration.get());
            if (nutrition != null) nutrition.releaseNative(player);
            PENDING.set(new Pending(player, original, level.getGameTime(), new FoodFinishScope.CupOutcome(hydrated, nutrition != null)));
        } else {
            PENDING.set(new Pending(player, original, level.getGameTime(), FoodFinishScope.CupOutcome.REFUSED));
        }
        return nativeResult;
    }

    private static ItemStack refuse(ServerPlayer player, Level level, ItemStack stack) {
        PENDING.set(new Pending(player, stack, level.getGameTime(), FoodFinishScope.CupOutcome.REFUSED));
        return stack;
    }
}
