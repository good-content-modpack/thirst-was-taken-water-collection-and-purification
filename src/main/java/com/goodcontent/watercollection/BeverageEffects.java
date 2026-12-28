package com.goodcontent.watercollection;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import com.goodcontent.watercollection.mixin.BeverageEffectAccess;
import com.goodcontent.watercollection.mixin.BeverageEffectNotify;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/** Award only newly consumed ticks, without removing/recreating an existing native effect. */
final class BeverageEffects {
    private BeverageEffects() {}
    static void release(ServerPlayer player, List<DrinkCatalogue.Effect> effects, double from, double to) {
        for (var dose : effects) {
            int earned = FractionalCredit.delta(dose.duration(), from, to);
            if (earned == 0) continue;
            var effect = ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation(dose.id()));
            if (effect == null || effect.isInstantenous()) throw new IllegalStateException("Unsupported timed drink effect: " + dose.id());
            var active = player.getEffect(effect);
            if (active != null && (active.isInfiniteDuration() || active.getAmplifier() > dose.amplifier())) continue;
            var incoming = new MobEffectInstance(effect, earned, dose.amplifier(),
                    active != null && active.isAmbient(), active == null || active.isVisible(), active == null || active.showIcon());
            float absorption = player.getAbsorptionAmount();
            if (active != null && active.getAmplifier() == dose.amplifier()) {
                // An in-place extension must honor the same native/Forge applicability veto as addEffect.
                if (!player.canBeAffected(incoming) || player.getEffect(effect) != active
                        || active.getAmplifier() != dose.amplifier() || active.isInfiniteDuration()) continue;
                int previous = active.getDuration();
                int duration = extendedDuration(previous, earned, dose.duration());
                if (duration != previous) {
                    BeverageEffectCadence.extend(player, effect, dose.amplifier(), previous);
                    ((BeverageEffectAccess) (Object) active).drinks$duration(duration);
                    ((BeverageEffectNotify) player).drinks$updated(active, false, player);
                }
            } else {
                if (!player.addEffect(incoming)) continue;
                BeverageEffectCadence.ended(player, effect);
            }
            if (effect == MobEffects.ABSORPTION) {
                // Native on-apply grants a full shield. Award only the share represented by
                // newly earned whole ticks, including any sub-tick entitlement carried into this sip.
                player.setAbsorptionAmount(shieldAfter(absorption, dose.amplifier(), earned, dose.duration()));
            }
        }
    }

    static int extendedDuration(int previous, int earned, int cap) {
        return previous >= cap ? previous : Math.min(cap, previous + earned);
    }

    static float shieldAfter(float absorption, int amplifier, int earned, int total) {
        float cap = 4 * (amplifier + 1);
        return Math.max(absorption, Math.min(cap, absorption + (float) (cap * ((double) earned / total))));
    }
}
