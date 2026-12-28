package com.goodcontent.watercollection;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class WeakCompletionClaimsTest {
    private record Finish(String serving) {}

    @Test void equalButIndependentlyPostedEventsAreDistinct() {
        var claims = new WeakCompletionClaims();
        var first = new Finish("soup");
        var second = new Finish("soup");
        assertEquals(first, second);
        assertTrue(claims.claim(first));
        assertTrue(claims.claim(second));
        assertFalse(claims.claim(first));
        assertFalse(claims.claim(second));
    }

    @Test void activeDispatchRemainsClaimedDuringOtherCompletions() {
        var claims = new WeakCompletionClaims();
        Object dispatch = new Object();
        assertTrue(claims.claim(dispatch));
        for (int i = 0; i < 4097; ++i) assertTrue(claims.claim(new Object()));
        assertFalse(claims.claim(dispatch));
        claims.clear();
        assertTrue(claims.claim(dispatch));
    }
}
