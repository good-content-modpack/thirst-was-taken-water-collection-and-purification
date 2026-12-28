package com.goodcontent.watercollection;

import com.goodcontent.watercollection.diagnostics.PlaytestLog;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class SipBudgetTest {
    @Test void countIncludesAnEmptyPurchaseButNotARefusedAttempt() {
        var calls = new AtomicInteger();
        var budget = new WaterDrinking.PurchaseBudget<>(() -> { calls.incrementAndGet(); return null; }, 1);
        assertNull(budget.attempt());
        assertTrue(budget.exhausted());
        assertNull(budget.attempt());
        assertEquals(1, budget.attempts());
        assertEquals(calls.get(), budget.attempts());
    }

    @Test void focusedFractionTraceHasAUniqueOperationWithoutDebug() {
        var focus = new Properties();
        focus.setProperty("bc.playtest.trace.water_collection.dimension", "minecraft:overworld");
        focus.setProperty("bc.playtest.trace.water_collection.pos", "0,1,2");
        var log = new PlaytestLog("water_collection", new PlaytestLog.Sink() {
            public boolean enabled(String category, String level) { return category.equals("fraction") && level.equals("TRACE"); }
            public void write(String category, String level, String message) { fail("Only allocate a diagnostic ID"); }
        }, () -> 0L, focus);
        long first = WaterDiagnostics.begin(log), next = WaterDiagnostics.begin(log);
        assertTrue(first > 0);
        assertEquals(first + 1, next);
    }
}
