package com.goodcontent.watercollection;

import com.goodcontent.watercollection.api.ServingHydration;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Shared read-only interpretation of the legacy water-bottle cursor and native effect metadata. */
final class WaterBottlePortion {
    static final String LEGACY_FRACTION = "BetterContentSippedFraction";
    private WaterBottlePortion() {}

    static double legacyFraction(CompoundTag tag) {
        return tag == null || !tag.contains(LEGACY_FRACTION, Tag.TAG_ANY_NUMERIC) ? 0
                : WaterBottleConsumption.normalizeFraction(tag.getDouble(LEGACY_FRACTION));
    }

    static ServingHydration.Profile remaining(CompoundTag tag) {
        var release = WaterBottleConsumption.calculate(4, 4, 5, legacyFraction(tag));
        return new ServingHydration.Profile(release.thirstRestored(), release.quenchedRestored());
    }

    static boolean allowAutomaticEffects(CompoundTag tag) {
        // Only an absent/empty native effect list has no effect payment to conserve.
        Tag effects = tag == null ? null : tag.get("CustomPotionEffects");
        return effects == null || effects instanceof ListTag list && list.isEmpty();
    }
}
