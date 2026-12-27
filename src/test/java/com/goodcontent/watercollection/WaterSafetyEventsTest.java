package com.goodcontent.watercollection;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class WaterSafetyEventsTest {
    @Test void onlyAnActualThirstDecreaseRevealsTheLesson() {
        assertTrue(WaterSafetyEvents.revealsOnDrop(20, 19));
        assertTrue(WaterSafetyEvents.revealsOnDrop(7, 6));
        assertFalse(WaterSafetyEvents.revealsOnDrop(19, 19));
        assertFalse(WaterSafetyEvents.revealsOnDrop(10, 14));
        assertFalse(WaterSafetyEvents.revealsOnDrop(0, -1));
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
