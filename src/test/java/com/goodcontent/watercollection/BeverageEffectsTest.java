package com.goodcontent.watercollection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BeverageEffectsTest {
    @Test void firstExtensionKeepsTheNextNativePulseAndDoesNotShortenCappedEffects() {
        assertEquals(1250, BeverageEffects.extendedDuration(1250, 40, 1200));
        assertEquals(1290, BeverageEffects.extendedDuration(1250, 40, 1600));
        assertEquals(0, BeverageEffectCadence.nativePhase(1250) % 50);
        assertEquals(49, BeverageEffectCadence.nextPhase(BeverageEffectCadence.nativePhase(1250)) % 50);
        assertEquals(3999, BeverageEffectCadence.nextPhase(BeverageEffectCadence.nativePhase(4000)));
        assertEquals(4000, BeverageEffectCadence.nextPhase(1));
    }

    @Test void subTickSlicesEarnTheSameShieldAsOneFullServing() {
        float shield = 0;
        int duration = 1200;
        int slices = duration * 2;
        for (int i = 0; i < slices; i++) {
            int earned = FractionalCredit.delta(duration, (double) i / slices, (double) (i + 1) / slices);
            shield = BeverageEffects.shieldAfter(shield, 0, earned, duration);
        }
        assertEquals(BeverageEffects.shieldAfter(0, 0, duration, duration), shield, 0.0001f);
        assertEquals(8, BeverageEffects.shieldAfter(8, 0, duration, duration));
    }
}
