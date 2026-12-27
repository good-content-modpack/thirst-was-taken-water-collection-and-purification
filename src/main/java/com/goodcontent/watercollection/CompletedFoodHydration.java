package com.goodcontent.watercollection;

import com.goodcontent.watercollection.api.ServingHydration;
import dev.ghen.thirst.foundation.common.capability.ModCapabilities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Drinking-water owns this ledger, distinct from PlayerWaterReserve. */
public final class CompletedFoodHydration {
    static final String KEY = "water_collection:completed_food";
    private CompletedFoodHydration() {}

    public static boolean complete(ServerPlayer player, long sequence, ServingHydration.Profile profile) {
        if (!player.server.isSameThread()) throw new IllegalStateException("Food completion must run on server thread");
        var thirst = player.getCapability(ModCapabilities.PLAYER_THIRST).resolve().orElse(null);
        if (thirst == null) return false;
        var before = read(player);
        if (before == null) return false; // A corrupt replay floor is not first use.
        var result = FoodHydrationLedger.complete(before, sequence, profile.hydration(), profile.quenching(),
                thirst.getThirst(), thirst.getQuenched());
        if (!result.accepted()) return false;
        return FoodFinishScope.creditOnce(player, () -> {
            // Persist the receipt first. No event/callback can retry this receipt for a second award.
            write(player, result.state());
            thirst.setThirst(thirst.getThirst() + result.hydration());
            thirst.setQuenched(Math.min(thirst.getThirst(), thirst.getQuenched() + result.quenching()));
            thirst.updateThirstData(player);
            return true;
        });
    }

    /** Water-owned sequence allocation, shared with all completed food/placed/cup credits.
     * Call exactly once after a real native cup debit. The existing ledger persists
     * the sequence before applying credit and conserves subunit tea hydration. */
    static boolean completeNativeCup(ServerPlayer player, ServingHydration.Profile profile) {
        if (!player.server.isSameThread()) throw new IllegalStateException("Native cup completion must run on server thread");
        var sequence = nextFoodSequence(player);
        return sequence.isPresent() && complete(player, sequence.getAsLong(), profile);
    }

    /** Read-only preflight. A rejected or missing Thirst receipt must not consume the
     * Cooking callback token, nutrition entitlement or separately paid Spice charge. */
    public static java.util.OptionalLong nextFoodSequence(ServerPlayer player) {
        if (!player.server.isSameThread()) throw new IllegalStateException("Food completion must run on server thread");
        if (player.getCapability(ModCapabilities.PLAYER_THIRST).resolve().isEmpty())
            return java.util.OptionalLong.empty();
        var state = read(player);
        if (state == null || state.sequence() == Long.MAX_VALUE) return java.util.OptionalLong.empty();
        return java.util.OptionalLong.of(state.sequence() + 1);
    }

    static FoodHydrationLedger.State read(Player player) { return decode(player.getPersistentData()); }

    private static Tag savedLedger(CompoundTag playerData) {
        Tag persisted = playerData.get(Player.PERSISTED_NBT_TAG);
        // A malformed parent is also an unreadable ledger, not proof there has never been credit.
        return persisted instanceof CompoundTag parent ? parent.get(KEY) : persisted;
    }

    static FoodHydrationLedger.State decode(CompoundTag playerData) {
        Tag raw = savedLedger(playerData);
        if (raw == null) return FoodHydrationLedger.State.EMPTY;
        if (!(raw instanceof CompoundTag data) || !data.contains("sequence", Tag.TAG_LONG)
                || data.getLong("sequence") < 0) return null;
        return new FoodHydrationLedger.State(data.getLong("sequence"), remainder(data, "hydration"), remainder(data, "quenching"));
    }

    private static double remainder(CompoundTag data, String key) {
        if (!data.contains(key, Tag.TAG_DOUBLE)) return 0;
        double value = data.getDouble(key);
        return Double.isFinite(value) && value >= 0 && value < 1 ? value : 0;
    }

    static void copyLedger(CompoundTag source, CompoundTag target) {
        Tag raw = savedLedger(source);
        if (raw == null) return;
        var parent = target.getCompound(Player.PERSISTED_NBT_TAG);
        parent.put(KEY, raw.copy()); // Preserve unreadable bytes and the replay floor across respawn.
        target.put(Player.PERSISTED_NBT_TAG, parent);
    }

    static void write(Player player, FoodHydrationLedger.State state) {
        var persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var data = new CompoundTag();
        data.putLong("sequence", state.sequence()); data.putDouble("hydration", state.hydrationRemainder());
        data.putDouble("quenching", state.quenchingRemainder()); persisted.put(KEY, data);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        if (!event.getEntity().level().isClientSide) copyLedger(event.getOriginal().getPersistentData(), event.getEntity().getPersistentData());
    }
}
