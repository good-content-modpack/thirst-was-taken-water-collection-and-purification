package com.goodcontent.watercollection;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.function.Supplier;

/** Exact extracted KC RecipeItem inventory stacks, NEVER its card template rows. */
public final class NativeCardPaidInputs {
    private NativeCardPaidInputs() {}
    private static final ThreadLocal<Operation> CURRENT = new ThreadLocal<>();
    private static final class Operation {
        final List<ItemStack> extracted = new ArrayList<>();
        boolean invalid;
        boolean inserting;
    }
    public static <T> T scoped(Supplier<T> nativeCall) {
        Operation parent = CURRENT.get();
        Operation active = new Operation(); CURRENT.set(active);
        try { return nativeCall.get(); }
        finally { if (parent == null) CURRENT.remove(); else CURRENT.set(parent); }
    }
    /** The native IItemHandler has ALREADY returned exactly what it charged. */
    public static void extracted(ItemStack paid) {
        Operation op = CURRENT.get();
        if (op == null || paid == null || paid.isEmpty()) return;
        try {
            NativeDrinkFacts.validateStack(paid);
            if (paid.getCount() > 9 || op.extracted.size() + paid.getCount() > 9) { op.invalid = true; return; }
            for (int i = 0; i < paid.getCount(); i++) op.extracted.add(paid.copyWithCount(1));
        } catch (RuntimeException unresolved) { op.invalid = true; NativeDrinkProduction.unsupported("card actual extracted source", unresolved); }
    }
    public static void nativeInsertion(Runnable actualNativeInsertion) {
        Operation op = CURRENT.get();
        if (op == null) { actualNativeInsertion.run(); return; }
        op.inserting = true;
        try { actualNativeInsertion.run(); }
        finally { op.inserting = false; }
    }
    /** Correlate real extracted items to KC's template-filled native slots BY item identity.
     * Same-ID distinct-NBT stacks queue in payment order; no paid original is doubled. */
    public static CompoundTag paidFor(List<ItemStack> nativeSlots, List<ItemStack> writtenTemplates) {
        Operation op = CURRENT.get();
        if (op == null || !op.inserting || op.invalid) return new CompoundTag();
        Map<Item, ArrayDeque<ItemStack>> byItem = new IdentityHashMap<>();
        for (ItemStack actual : op.extracted)
            byItem.computeIfAbsent(actual.getItem(), ignored -> new ArrayDeque<>()).addLast(actual);
        CompoundTag result = new CompoundTag();
        for (int slot = 0; slot < Math.min(nativeSlots.size(), writtenTemplates.size()); slot++) {
            ItemStack template = writtenTemplates.get(slot);
            if (template.isEmpty()) continue;
            ItemStack inserted = nativeSlots.get(slot);
            ArrayDeque<ItemStack> originals = byItem.get(template.getItem());
            if (inserted.getCount() != 1 || !inserted.is(template.getItem()) || originals == null || originals.isEmpty())
                return new CompoundTag();
            result.put(Integer.toString(slot), originals.removeFirst().save(new CompoundTag()));
        }
        if (byItem.values().stream().anyMatch(q -> !q.isEmpty())) return new CompoundTag();
        return boundedPayment(result);
    }

    static CompoundTag boundedPayment(CompoundTag paidSlots) {
        return mergePayment(new CompoundTag(), paidSlots);
    }

    /** Retain untouched facts if the combined paid map cannot fit. Replaced slots were already cleared. */
    public static CompoundTag mergePayment(CompoundTag untouched, CompoundTag paidSlots) {
        CompoundTag candidate = untouched.copy().merge(paidSlots);
        try {
            NativeDrinkFacts.validate(candidate);
            return candidate;
        } catch (IllegalArgumentException unsupported) {
            NativeDrinkProduction.unsupported("card actual paid slot map", unsupported);
            return untouched;
        }
    }
}
