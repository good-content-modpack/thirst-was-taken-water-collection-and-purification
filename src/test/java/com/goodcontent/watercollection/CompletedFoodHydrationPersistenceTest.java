package com.goodcontent.watercollection;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CompletedFoodHydrationPersistenceTest {
    @Test void missingAndMalformedRemaindersDoNotEraseValidReplayFloorAcrossClone() {
        var saved = new CompoundTag();
        saved.putLong("sequence", 12);
        saved.putDouble("quenching", .75);
        var player = withLedger(saved);
        var replacement = withLedger(new CompoundTag());
        replacement.getCompound(Player.PERSISTED_NBT_TAG).putInt("unrelated", 4);
        CompletedFoodHydration.copyLedger(player, replacement);
        saved.putDouble("quenching", Double.NaN);
        var state = CompletedFoodHydration.decode(replacement);
        assertEquals(new FoodHydrationLedger.State(12, 0, .75), state);
        assertEquals(new FoodHydrationLedger.State(12, 0, 0), CompletedFoodHydration.decode(player));
        assertEquals(4, replacement.getCompound(Player.PERSISTED_NBT_TAG).getInt("unrelated"));
        assertFalse(FoodHydrationLedger.complete(state, 12, 5, 5, 0, 0).accepted());
        assertTrue(FoodHydrationLedger.complete(state, 13, 5, 5, 0, 0).accepted());
    }

    @Test void unreadableReplayFloorIsPreservedNotConvertedToFirstUse() {
        assertEquals(FoodHydrationLedger.State.EMPTY, CompletedFoodHydration.decode(new CompoundTag()));
        var saved = new CompoundTag();
        saved.putInt("sequence", 12);
        var player = withLedger(saved);
        var replacement = new CompoundTag();
        CompletedFoodHydration.copyLedger(player, replacement);
        assertNull(CompletedFoodHydration.decode(player));
        assertNull(CompletedFoodHydration.decode(replacement));
        assertEquals(player, replacement);
        var wrongParent = new CompoundTag();
        wrongParent.put(Player.PERSISTED_NBT_TAG, StringTag.valueOf("opaque"));
        assertNull(CompletedFoodHydration.decode(wrongParent));
        CompletedFoodHydration.copyLedger(wrongParent, replacement);
        assertNull(CompletedFoodHydration.decode(replacement));
        assertEquals(StringTag.valueOf("opaque"), replacement.getCompound(Player.PERSISTED_NBT_TAG).get(CompletedFoodHydration.KEY));
    }

    private static CompoundTag withLedger(CompoundTag ledger) {
        var player = new CompoundTag();
        var parent = new CompoundTag();
        parent.put(CompletedFoodHydration.KEY, ledger);
        player.put(Player.PERSISTED_NBT_TAG, parent);
        return player;
    }
}
