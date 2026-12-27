package com.goodcontent.watercollection;

import com.goodcontent.watercollection.api.ServingHydration;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WaterBottlePortionTest {
    @Test void manualReadUsesOnlyTheRemainingLegacyShareWithoutChangingTheStackTag() {
        assertEquals(new ServingHydration.Profile(4, 5), WaterBottlePortion.remaining(null));
        var legacy = new CompoundTag();
        legacy.putDouble(WaterBottlePortion.LEGACY_FRACTION, .5);
        var before = legacy.copy();
        assertEquals(new ServingHydration.Profile(2, 3), WaterBottlePortion.remaining(legacy));
        assertEquals(new ServingHydration.Profile(2, 3), WaterBottlePortion.remaining(legacy));
        assertEquals(before, legacy);
        legacy.putDouble(WaterBottlePortion.LEGACY_FRACTION, Math.nextDown(1.0));
        assertEquals(ServingHydration.Profile.ZERO, WaterBottlePortion.remaining(legacy));
    }

    @Test void effectClaimIsNotARepresentableAutomaticWaterPortion() {
        var tag = new CompoundTag();
        tag.putString("Potion", "minecraft:water");
        assertTrue(WaterBottlePortion.allowAutomaticEffects(tag));
        var effects = new ListTag();
        tag.put("CustomPotionEffects", effects);
        assertTrue(WaterBottlePortion.allowAutomaticEffects(tag));
        effects.add(new CompoundTag());
        assertFalse(WaterBottlePortion.allowAutomaticEffects(tag));
        tag.putString("CustomPotionEffects", "unreadable");
        assertFalse(WaterBottlePortion.allowAutomaticEffects(tag));
    }

    @Test void explicitDirtyAndCleanTagsAreDistinctFromNativeUntaggedWater() {
        assertFalse(WaterQuality.explicit(null));
        var tag = new CompoundTag();
        assertFalse(WaterQuality.explicit(tag));
        tag.putInt("Purity", 0);
        assertTrue(WaterQuality.explicit(tag));
        tag.putInt("Purity", 3);
        assertTrue(WaterQuality.explicit(tag));
        tag.putString("Purity", "not numeric");
        assertFalse(WaterQuality.explicit(tag));
    }
}
