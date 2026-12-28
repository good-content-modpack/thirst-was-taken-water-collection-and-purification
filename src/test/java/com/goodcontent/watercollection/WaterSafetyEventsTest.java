package com.goodcontent.watercollection;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class WaterSafetyEventsTest {
    @Test void onlyAnActualThirstDecreaseRevealsTheLesson() {
        assertTrue(WaterSafetyEvents.revealsOnDrop(20, 19));
        assertTrue(WaterSafetyEvents.revealsOnDrop(7, 6));
        assertFalse(WaterSafetyEvents.revealsOnDrop(19, 19));
        assertFalse(WaterSafetyEvents.revealsOnDrop(10, 14));
        assertFalse(WaterSafetyEvents.revealsOnDrop(0, -1));
    }

    @Test void acquiringALowBaselineDoesNotReportAThirstLoss() {
        var data = new CompoundTag();
        assertFalse(WaterSafetyEvents.observe(data, 12));
        assertFalse(WaterSafetyEvents.observe(data, 12));
        assertTrue(WaterSafetyEvents.observe(data, 11));
        assertFalse(WaterSafetyEvents.observe(data, 11));
        assertFalse(WaterSafetyEvents.observe(new CompoundTag(), 11)); // Replacement player.
    }

    @Test void reopenedEpisodeIsFreshEvenWithoutAnyElapsedTicks() {
        var data = new CompoundTag();
        var player = UUID.fromString("98dad244-de46-4e91-b92e-d28a2757596b");
        WaterSafetyEpisodes.remember(data, player + ":thirst:42");
        assertNull(WaterSafetyEpisodes.begin(data, player), "Persisted pre-UUID correlation must survive");
        WaterSafetyEpisodes.complete(data, legacy -> assertEquals(player + ":thirst:42", legacy));
        var first = WaterSafetyEpisodes.begin(data, player);
        assertNotNull(first);
        assertNull(WaterSafetyEpisodes.begin(data, player));
        WaterSafetyEpisodes.complete(data, token -> assertEquals(first, token));
        var second = WaterSafetyEpisodes.begin(data, player);
        assertNotNull(second);
        assertNotEquals(first, second);
    }

    @Test void completionRequiresTheExactMaximumPurityTier() {
        assertTrue(WaterSafetyEvents.isSafePurity(3, 3));
        assertFalse(WaterSafetyEvents.isSafePurity(2, 3));
        assertFalse(WaterSafetyEvents.isSafePurity(4, 3));
    }

    @Test void onlyPortableNonEmptyEpisodeTokensCanComplete() {
        assertTrue(WaterSafetyEpisodes.validToken("player:thirst:123"));
        assertFalse(WaterSafetyEpisodes.validToken(""));
        assertFalse(WaterSafetyEpisodes.validToken("contains a space"));
        assertFalse(WaterSafetyEpisodes.validToken("x".repeat(129)));
    }

    @Test void reentrantCompletionDoesNotReplayOrEraseTheNextEpisode() {
        var data = new CompoundTag();
        var reported = new ArrayList<String>();
        WaterSafetyEpisodes.remember(data, "player:thirst:old");
        WaterSafetyEpisodes.complete(data, token -> {
            reported.add(token);
            WaterSafetyEpisodes.complete(data, ignored -> fail("Old token replayed during its own notification"));
            WaterSafetyEpisodes.remember(data, "player:thirst:next");
        });
        WaterSafetyEpisodes.complete(data, reported::add);
        WaterSafetyEpisodes.complete(data, ignored -> fail("New token replayed"));
        assertEquals(List.of("player:thirst:old", "player:thirst:next"), reported);
    }

    @Test void repeatedThirstDropsDoNotRestartAnActiveEpisode() {
        assertTrue(WaterSafetyEpisodes.shouldStartEpisode(""));
        assertTrue(WaterSafetyEpisodes.shouldStartEpisode("invalid token"));
        assertFalse(WaterSafetyEpisodes.shouldStartEpisode("player:thirst:123"));
    }
}
