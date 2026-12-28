package com.goodcontent.watercollection;

import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class FoodFinishScopeTest {
    @Test void bothListenerOrdersCanCreditOnePhysicalFinishOnlyOnce() {
        var player = new Object(); var item = new Object();
        for (boolean providerFirst : new boolean[]{true, false}) {
            var auto = new AtomicInteger(); var provider = new AtomicInteger();
            Runnable automatic = () -> FoodFinishScope.creditOnce(player, () -> { auto.incrementAndGet(); return true; });
            Runnable explicit = () -> FoodFinishScope.creditOnce(player, () -> { provider.incrementAndGet(); return true; });
            FoodFinishScope.dispatch(player, item, FoodFinishScope.CupOutcome.NATIVE, true, () -> {
                if (providerFirst) { explicit.run(); automatic.run(); }
                else { automatic.run(); explicit.run(); }
                return null;
            });
            assertEquals(1, auto.get() + provider.get());
        }
    }

    @Test void refusedCupBlocksNativeAndProviderCreditOnlyForItsOwnFinish() {
        var player = new Object(); var item = new Object(); var different = new Object();
        FoodFinishScope.dispatch(player, item, FoodFinishScope.CupOutcome.REFUSED, false, () -> {
            assertTrue(FoodFinishScope.cup(player, item).suppressThirst());
            assertTrue(FoodFinishScope.cup(null, item).suppressNutrition());
            assertFalse(FoodFinishScope.cup(player, different).suppressThirst());
            assertFalse(FoodFinishScope.creditOnce(player, () -> fail("refused cup was credited")));
            FoodFinishScope.dispatch(player, different, FoodFinishScope.CupOutcome.NATIVE, true, () -> {
                assertTrue(FoodFinishScope.creditOnce(player, () -> true));
                return null;
            });
            assertTrue(FoodFinishScope.cup(null, item).suppressNutrition());
            return null;
        });
        assertFalse(FoodFinishScope.cup(player, item).suppressThirst());
        assertTrue(FoodFinishScope.creditOnce(player, () -> true));
    }

    @Test void unpaidFoodCannotUseEitherFinishRouteButPaidContainersStillCan() {
        var player = new Object(); var item = new Object();
        assertFalse(FoodFinishScope.observedDebit(1, 1, 1, true)); // unchanged use
        assertFalse(FoodFinishScope.observedDebit(1, 1, 1, false)); // no observed spend for unrelated result
        assertFalse(FoodFinishScope.observedDebit(3, 2, 2, false)); // unrelated replacement with expected count
        assertTrue(FoodFinishScope.observedDebit(3, 2, 2, true));
        assertTrue(FoodFinishScope.observedDebit(1, 0, 1, false)); // last serving returned a container
        FoodFinishScope.dispatch(player, item, FoodFinishScope.CupOutcome.NATIVE, false, () -> {
            assertFalse(FoodFinishScope.paid(player, item));
            assertFalse(FoodFinishScope.creditOnce(player, () -> fail("unpaid item credited")));
            return null;
        });
    }

    @Test void thrownCallbackUnwindsScopeAndNoPaymentCanLeakToNextFinish() {
        var player = new Object(); var item = new Object();
        assertThrows(IllegalStateException.class, () -> FoodFinishScope.dispatch(player, item,
                FoodFinishScope.CupOutcome.NATIVE, true, () -> FoodFinishScope.creditOnce(player, () -> { throw new IllegalStateException(); })));
        assertTrue(FoodFinishScope.dispatch(player, item, FoodFinishScope.CupOutcome.NATIVE, true, () -> {
            assertFalse(FoodFinishScope.creditOnce(player, () -> false));
            return FoodFinishScope.creditOnce(player, () -> true);
        }));
    }
}
