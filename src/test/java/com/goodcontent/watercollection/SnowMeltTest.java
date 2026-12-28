package com.goodcontent.watercollection;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.goodcontent.watercollection.SnowMeltHandler.Cell.*;
import static com.goodcontent.watercollection.SnowMeltHandler.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

class SnowMeltTest {
    @Test void savedDeadlineSurvivesReloadButDoesNotLeakToAnotherLevel() {
        var pos = new BlockPos(15, 64, -16);
        var original = new SnowMeltData();
        original.schedule(pos, 700);
        original.schedule(pos, 725);
        var reloaded = SnowMeltData.load(original.save(new CompoundTag()));
        var otherLevel = SnowMeltData.load(new CompoundTag());
        assertTrue(otherLevel.due(751).isEmpty());
        assertTrue(reloaded.due(699).isEmpty());
        assertEquals(Map.of(pos, 700L), reloaded.due(700));
        reloaded.settle(pos, 700, 800L);
        assertTrue(reloaded.due(799).isEmpty());
        assertEquals(Map.of(pos, 800L), SnowMeltData.load(reloaded.save(new CompoundTag())).due(800));
        reloaded.settle(pos, 800, null);
        assertTrue(reloaded.due(900).isEmpty());
    }

    @Test void pendingInteractionDoesNotPostponeWorkAndStaleAttemptsCannotEraseTheRetry() {
        var data = new SnowMeltData();
        var snow = new BlockPos(3, 64, 3);
        var later = new BlockPos(4, 64, 3);
        data.schedule(snow, 100);
        data.schedule(snow, 199); // Interaction one tick before original deadline.
        data.schedule(later, 200);
        assertTrue(data.due(99).isEmpty());
        var attempt = data.due(100);
        assertEquals(Map.of(snow, 100L), attempt);
        data.settle(snow, 100, 210L);
        data.settle(snow, attempt.get(snow), null);
        assertEquals(Map.of(later, 200L), data.due(200));
        data.schedule(snow, 205);
        assertEquals(Map.of(snow, 205L, later, 200L), data.due(205));
        data.settle(snow, 205, null);
        assertEquals(Map.of(later, 200L), data.due(1000));
    }

    @Test void unlitNeighborhoodIsClassifiedOnceAndFutureWorkDoesNotJoinIt() {
        var snow = new BlockPos(0, 72, 0);
        var visited = new java.util.HashSet<BlockPos>();
        assertEquals(RETRY, SnowMeltHandler.evaluate(snow, pos -> {
            assertTrue(visited.add(pos.immutable()), "duplicate classification");
            return pos.equals(snow) ? SNOW : UNLIT_FIRE;
        }));
        assertEquals(27, visited.size());
    }

    @Test void boundaryAndUnlitCampfireKeepPendingWorkWithoutTreatingUnknownAsAir() {
        var snow = new BlockPos(15, 64, 15);
        assertEquals(RETRY, SnowMeltHandler.evaluate(snow, pos -> {
            assertEquals(snow, pos); // No neighboring lookup when the target is absent.
            return UNAVAILABLE;
        }));
        assertEquals(RETRY, SnowMeltHandler.evaluate(snow,
                pos -> pos.equals(snow) ? SNOW : pos.getX() == 16 ? UNAVAILABLE : UNLIT_FIRE));
        assertEquals(RETRY, SnowMeltHandler.evaluate(snow, pos -> pos.equals(snow) ? SNOW : UNLIT_FIRE));
        assertEquals(MELT, SnowMeltHandler.evaluate(snow, pos -> pos.equals(snow) ? SNOW : LIT_FIRE));
        assertEquals(REMOVE, SnowMeltHandler.evaluate(snow, pos -> pos.equals(snow) ? SNOW : OTHER));
    }
}
