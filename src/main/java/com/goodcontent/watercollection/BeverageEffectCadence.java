package com.goodcontent.watercollection;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Set;

/** Replenishing duration must not reset periodic healing/damage/saturation-spending phase. */
public final class BeverageEffectCadence {
    private static final String KEY = "water_collection:effect_cadence";
    private static final Set<String> PERIODIC = Set.of("minecraft:regeneration", "minecraft:poison",
            "minecraft:wither", "brewinandchewin:sweet_heart", "farmersdelight:comfort");
    private BeverageEffectCadence() {}

    static void extend(ServerPlayer player, MobEffect effect, int amplifier, int previousDuration) {
        var key = ForgeRegistries.MOB_EFFECTS.getKey(effect);
        if (key == null || !PERIODIC.contains(key.toString())) return;
        String id = key.toString();
        CompoundTag clocks = player.getPersistentData().getCompound(KEY);
        if (clocks.contains(id) && clocks.getCompound(id).getInt("amplifier") == amplifier) return;
        CompoundTag clock = new CompoundTag();
        clock.putInt("amplifier", amplifier);
        clock.putInt("phase", nativePhase(previousDuration));
        clocks.put(id, clock);
        player.getPersistentData().put(KEY, clocks);
    }

    // 4000 is a common multiple of all authored base periods (20,25,40,50,80).
    static int nativePhase(int nativeDuration) { return Math.floorMod(nativeDuration - 1, 4000) + 1; }
    static int nextPhase(int phase) { return nativePhase(phase - 1); }

    /** Called at the real native effect tick, not an additional healing/damage tick. */
    public static boolean shouldTick(LivingEntity entity, MobEffect effect, int duration, int amplifier) {
        if (!(entity instanceof ServerPlayer player)) return effect.isDurationEffectTick(duration, amplifier);
        var key = ForgeRegistries.MOB_EFFECTS.getKey(effect);
        if (key == null || !PERIODIC.contains(key.toString())) return effect.isDurationEffectTick(duration, amplifier);
        String id = key.toString();
        CompoundTag clocks = player.getPersistentData().getCompound(KEY);
        if (!clocks.contains(id)) return effect.isDurationEffectTick(duration, amplifier);
        CompoundTag clock = clocks.getCompound(id);
        if (clock.getInt("amplifier") != amplifier) {
            clocks.remove(id);
            return effect.isDurationEffectTick(duration, amplifier);
        }
        if (clock.contains("phase", net.minecraft.nbt.Tag.TAG_INT)) {
            int phase = nativePhase(clock.getInt("phase"));
            clock.putInt("phase", nextPhase(phase));
            return effect.isDurationEffectTick(phase, amplifier);
        }
        // Preserve the already-running cadence of a saved legacy clock until its effect ends.
        int elapsed = Math.floorMod(clock.getInt("elapsed"), 4000) + 1;
        clock.putInt("elapsed", elapsed);
        return effect.isDurationEffectTick(elapsed, amplifier);
    }

    public static void ended(LivingEntity entity, MobEffect effect) {
        if (entity instanceof ServerPlayer player) {
            var key = ForgeRegistries.MOB_EFFECTS.getKey(effect);
            if (key != null && PERIODIC.contains(key.toString())) {
                player.getPersistentData().getCompound(KEY).remove(key.toString());
            }
        }
    }
}
