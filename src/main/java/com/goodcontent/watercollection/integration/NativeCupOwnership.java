package com.goodcontent.watercollection.integration;

/** Completion ownership is narrower than the plant-food classifier. */
public final class NativeCupOwnership {
    private NativeCupOwnership() {}
    public static boolean typedWholeCompletion(boolean plant, boolean nativeCup, boolean suppressedThisFinish) {
        return plant || nativeCup && suppressedThisFinish;
    }
}
