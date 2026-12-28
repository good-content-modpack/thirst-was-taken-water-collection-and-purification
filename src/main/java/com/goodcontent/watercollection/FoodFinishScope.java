package com.goodcontent.watercollection;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** One synchronous native Finish dispatch, shared by automatic and provider credit. */
final class FoodFinishScope {
    record CupOutcome(boolean suppressThirst, boolean suppressNutrition) {
        static final CupOutcome NATIVE = new CupOutcome(false, false);
        static final CupOutcome REFUSED = new CupOutcome(true, true);
    }

    private static final ThreadLocal<Frame> ACTIVE = new ThreadLocal<>();
    private static final class Frame {
        final Object actor, serving;
        final CupOutcome cup;
        final boolean paid;
        boolean credited;

        Frame(Object actor, Object serving, CupOutcome cup, boolean paid) {
            this.actor = actor; this.serving = serving; this.cup = cup; this.paid = paid;
        }
    }
    private FoodFinishScope() {}

    static <T> T dispatch(Object actor, Object serving, CupOutcome cup, boolean paid, Supplier<T> nativeFinishEvent) {
        Frame parent = ACTIVE.get();
        ACTIVE.set(new Frame(actor, serving, cup, paid));
        try { return nativeFinishEvent.get(); }
        finally { if (parent == null) ACTIVE.remove(); else ACTIVE.set(parent); }
    }

    static boolean creditOnce(Object actor, BooleanSupplier credit) {
        Frame frame = ACTIVE.get();
        if (frame == null || frame.actor != actor) return credit.getAsBoolean();
        if (!frame.paid || frame.credited || frame.cup.suppressThirst()) return false;
        frame.credited = true; // Hold before callbacks; an exception may already have persisted the sequence.
        boolean accepted = credit.getAsBoolean();
        if (!accepted) frame.credited = false;
        return accepted;
    }

    static boolean paid(Object actor, Object serving) {
        Frame frame = ACTIVE.get();
        return frame != null && frame.actor == actor && frame.serving == serving && frame.paid;
    }

    static boolean observedDebit(int original, int remaining, int result, boolean resultIsOriginalItem) {
        if (original < 1 || remaining < original - 1 || remaining > original) return false;
        if (resultIsOriginalItem) return result == original - 1;
        // A consumed final item may become a different container (or empty hand).
        return original == 1 && (remaining == 0 || result == 0);
    }

    static CupOutcome cup(Object actor, Object serving) {
        Frame frame = ACTIVE.get();
        return frame != null && (actor == null || actor == frame.actor) && serving == frame.serving
                ? frame.cup : CupOutcome.NATIVE;
    }
}
