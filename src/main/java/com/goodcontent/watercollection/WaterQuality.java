package com.goodcontent.watercollection;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Keep Thirst's safe endpoint for compatibility; intermediate water is not purified. */
public final class WaterQuality {
    public static int normalize(int purity) {
        return purity == 3 ? 3 : 0;
    }

    /** Default dirty gameplay behavior is not an explicit tag for native fluid identity. */
    public static boolean explicit(CompoundTag tag) {
        return tag != null && tag.contains("Purity", Tag.TAG_ANY_NUMERIC);
    }

    private WaterQuality() {}
}
