package com.goodcontent.watercollection.integration;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NativeCupOwnershipTest {
    @Test void onlyCompleteClaimedPaidCupSuppressesNativeWholeFinish() {
        assertTrue(NativeCupOwnership.typedWholeCompletion(true, false, false)); // existing plants
        assertTrue(NativeCupOwnership.typedWholeCompletion(false, true, true)); // settled or refused in this Finish
        assertFalse(NativeCupOwnership.typedWholeCompletion(false, true, false)); // static provenance alone cannot suppress a native Finish
        assertFalse(NativeCupOwnership.typedWholeCompletion(false, false, false)); // untagged native cup
    }
}
