package com.goodcontent.watercollection;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;

/** Deduplicates one native event without retaining its actor or stacks after dispatch. */
final class WeakCompletionClaims {
    private final ReferenceQueue<Object> collected = new ReferenceQueue<>();
    private final Set<IdentityRef> entries = new HashSet<>();

    synchronized boolean claim(Object event) {
        if (event == null) throw new NullPointerException("completion event");
        drain();
        return entries.add(new IdentityRef(event, collected));
    }

    synchronized void clear() {
        entries.clear();
        drain();
    }

    private void drain() {
        for (var reference = collected.poll(); reference != null; reference = collected.poll()) entries.remove(reference);
    }

    private static final class IdentityRef extends WeakReference<Object> {
        private final int hash;
        IdentityRef(Object event, ReferenceQueue<Object> queue) {
            super(event, queue);
            hash = System.identityHashCode(event);
        }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            if (other == this) return true;
            Object event = get();
            return event != null && other instanceof IdentityRef ref && event == ref.get();
        }
    }
}
