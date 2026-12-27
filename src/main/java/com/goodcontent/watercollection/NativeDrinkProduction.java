package com.goodcontent.watercollection;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.MinecraftForge;
import com.goodcontent.watercollection.api.NativeDrinkProducedEvent;
import java.util.ArrayList;
import java.util.List;

/** Only attaches bounded physical facts to an actual KC assembled candidate. */
public final class NativeDrinkProduction {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private NativeDrinkProduction() {}

    public static void unsupported(String operation, RuntimeException reason) {
        LOG.warn("Native KC drink {} remains native; physical facts unavailable: {}", operation, reason.toString());
    }

    /** Never abort a native recipe AFTER it has spent its inputs or set status. */
    public static ItemStack safeDecorate(String route, ServerLevel level, ItemStack actualResult, CompoundTag base,
                                         List<ItemStack> nativeSlots, CompoundTag paidSlots) {
        try { return decorate(route, level, actualResult, base, nativeSlots, paidSlots); }
        catch (RuntimeException unsupported) { unsupported("result " + route, unsupported); return actualResult; }
    }

    public static CompoundTag base(String fluid, int millibuckets, ItemStack actualPaidSource, String kind) {
        CompoundTag data = new CompoundTag(); data.putInt("v", 1);
        data.putString("fluid", fluid == null ? "" : fluid);
        data.putString("kind", kind);
        data.putInt("millibuckets", millibuckets);
        if (actualPaidSource != null && !actualPaidSource.isEmpty())
            NativeDrinkFacts.validateStack(actualPaidSource); // before source.copyWithCount
        ItemStack paid = actualPaidSource == null || actualPaidSource.isEmpty()
                ? ItemStack.EMPTY : actualPaidSource.copyWithCount(1);
        data.put("source", paid.save(new CompoundTag()));
        return NativeDrinkFacts.bounded(data);
    }

    /** Preflight the sidecar before native insertion; leave an unrepresentable new slot unresolved. */
    public static CompoundTag preflightPaidSlot(CompoundTag known, int slot, ItemStack source) {
        return preflightPaidSlot(known, slot, () -> {
            NativeDrinkFacts.validateStack(source);
            return source.copyWithCount(1).save(new CompoundTag());
        });
    }

    static CompoundTag preflightPaidSlot(CompoundTag known, int slot, java.util.function.Supplier<CompoundTag> original) {
        String key = Integer.toString(slot);
        CompoundTag candidate = known.copy();
        try {
            CompoundTag payment = original.get();
            NativeDrinkFacts.requireOneStackTag(payment);
            candidate.put(key, payment);
            NativeDrinkFacts.validate(candidate);
        } catch (IllegalArgumentException unsupported) {
            candidate.remove(key); // even an old same-slot fact must not stand in for this payment
            unsupported("native paid input slot " + slot, unsupported);
        }
        return candidate;
    }

    /** Saved sidecar keys are canonical indices, not arbitrary numeric strings. */
    public static CompoundTag readPaidSlots(CompoundTag saved, int slots) {
        CompoundTag bounded = NativeDrinkFacts.bounded(saved);
        for (String key : List.copyOf(bounded.getAllKeys())) {
            if (key.length() != 1 || key.charAt(0) < '0' || key.charAt(0) > '8'
                    || key.charAt(0) - '0' >= slots || !bounded.contains(key, Tag.TAG_COMPOUND)) { bounded.remove(key); continue; }
            try { NativeDrinkFacts.requireOneStackTag(bounded.getCompound(key)); }
            catch (IllegalArgumentException malformed) { bounded.remove(key); }
        }
        return bounded;
    }

    /** Do not let saved teapot metadata claim a different fluid from the native tank. */
    public static CompoundTag teapotBaseForFluid(CompoundTag saved, ResourceLocation nativeFluid) {
        if (!saved.contains("v", Tag.TAG_INT) || saved.getInt("v") != 1) return saved; // opaque, not interpreted
        return nativeFluid != null && saved.contains("fluid", Tag.TAG_STRING) && nativeFluid.toString().equals(saved.getString("fluid"))
                ? saved : new CompoundTag();
    }

    /** A confirmed single-slot insertion replaces its facts even if capture failed. */
    public static CompoundTag installedTeapotInput(CompoundTag prospective, java.util.function.Supplier<CompoundTag> installed) {
        if (prospective == null || !prospective.contains("0", Tag.TAG_COMPOUND)) return new CompoundTag();
        return prospective.getCompound("0").equals(installed.get()) ? prospective : new CompoundTag();
    }

    /** Unknown saved versions remain opaque to production, not proof of payment. */
    static CompoundTag knownBase(String route, CompoundTag saved) {
        try {
            CompoundTag base = NativeDrinkFacts.bounded(saved);
            if (base.size() != 5 || !base.contains("v", Tag.TAG_INT) || base.getInt("v") != 1
                    || !base.contains("kind", Tag.TAG_STRING) || !base.contains("fluid", Tag.TAG_STRING)
                    || !base.contains("millibuckets", Tag.TAG_INT) || !base.contains("source", Tag.TAG_COMPOUND)) return new CompoundTag();
            String kind = base.getString("kind"), fluid = base.getString("fluid");
            int volume = base.getInt("millibuckets");
            if (route.equals("teapot") && kind.equals("dripstone_unknown") && volume == 0
                    && (fluid.isEmpty() || validFluidId(fluid))) return base;
            if (volume != 1000 || !validFluidId(fluid) || !(route.equals("stockpot") && kind.equals("stockpot_base")
                    || route.equals("teapot") && (kind.equals("placed_item") || kind.equals("portable_pickup")))) return new CompoundTag();
            NativeDrinkFacts.requireOneStackTag(base.getCompound("source"));
            return base;
        } catch (IllegalArgumentException malformed) { return new CompoundTag(); }
    }

    private static boolean validFluidId(String id) {
        var parsed = ResourceLocation.tryParse(id);
        return parsed != null && !parsed.getPath().isEmpty() && id.equals(parsed.toString());
    }

    public static ItemStack decorate(String route, ServerLevel level, ItemStack actualResult, CompoundTag base,
                                     List<ItemStack> nativeSlots, CompoundTag paidSlots) {
        if (!NativeDrinkFacts.isCup(actualResult)) return actualResult;
        String output = WaterSources.id(actualResult);
        // Native cooked result controls item/count. A missing source fact is not an
        // exception after somebody already paid; it stays an explicit unresolved receipt.
        CompoundTag known = knownBase(route, base);
        String fluid = known.getString("fluid");
        int volume = known.getInt("millibuckets");
        ItemStack source = ItemStack.EMPTY;
        if (volume != 0) try { source = NativeDrinkFacts.decodeOneStack(known.getCompound("source")); }
        catch (IllegalArgumentException unavailable) { unsupported("recorded native base", unavailable); }
        if (source.isEmpty()) volume = 0;
        List<NativeDrinkFacts.PaidInput> paid = new ArrayList<>();
        for (int slot = 0; slot < nativeSlots.size(); slot++) {
            ItemStack current = nativeSlots.get(slot);
            if (current.isEmpty()) continue;
            if (current.getCount() != 1) continue; // Not an observed one-unit payment.
            String key = Integer.toString(slot);
            if (!paidSlots.contains(key, Tag.TAG_COMPOUND)) continue;
            try {
                ItemStack original = NativeDrinkFacts.decodeOneStack(paidSlots.getCompound(key));
                if (original.is(current.getItem())) paid.add(new NativeDrinkFacts.PaidInput(slot, original));
            } catch (IllegalArgumentException unavailable) { unsupported("recorded native input slot " + key, unavailable); }
        }
        var receipt = new NativeDrinkFacts.Receipt(route, output, actualResult.getCount(), fluid, volume, source, paid);
        if (!receipt.complete()) LOG.warn("Native KC drink {} has incomplete actual paid sources; native cup remains usable without invented Diet/Spice profile", output);
        ItemStack credited = NativeDrinkFacts.decorate(actualResult, receipt);
        if (receipt.complete()) {
            List<ItemStack> actualPaid = new ArrayList<>();
            actualPaid.add(source.copyWithCount(1));
            for (var input : paid) actualPaid.add(input.original().copyWithCount(1));
            // Third-party annotation may mutate its working result but cannot erase
            // the physical entitlement or make an already-paid native recipe fail.
            ItemStack candidate = credited.copy();
            try {
                MinecraftForge.EVENT_BUS.post(new NativeDrinkProducedEvent(level, candidate, actualPaid));
                NativeDrinkFacts.validateClaimedCup(candidate);
                if (!candidate.is(credited.getItem()) || candidate.getCount() != credited.getCount()
                        || !candidate.hasTag() || !java.util.Objects.equals(candidate.getTag().get(NativeDrinkFacts.KEY),
                                credited.getTag().get(NativeDrinkFacts.KEY)))
                    throw new IllegalArgumentException("Produced-drink listener changed the paid cup identity or receipt");
                return candidate;
            } catch (RuntimeException unsupported) { unsupported("produced-drink annotation", unsupported); }
        }
        return credited;
    }
}
