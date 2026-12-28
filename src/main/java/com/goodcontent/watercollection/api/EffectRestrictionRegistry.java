package com.goodcontent.watercollection.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Pure deterministic restriction algebra, independent of game objects, registries, and probability draws. */
final class EffectRestrictionRegistry<K> {
    static final int MAX_DURATION = 1_200_000;
    static final int MAX_AMPLIFIER = 31;
    record Selected<K>(K id, int duration, int amplifier) {
        Selected {
            Objects.requireNonNull(id, "Null selected effect ID");
            if (duration < 1 || duration > MAX_DURATION || amplifier < 0 || amplifier > MAX_AMPLIFIER)
                throw new IllegalArgumentException("Invalid selected effect entitlement");
        }
    }
    record Bounds(boolean suppress, int maxDuration, int maxAmplifier) {
        Bounds { validateBounds(maxDuration, maxAmplifier); }
    }
    @FunctionalInterface interface Rule<K> { Bounds restrict(K paidSource, Selected<K> selected); }
    private final Map<K, Rule<K>> rules = new LinkedHashMap<>();
    private boolean frozen;
    static void validateBounds(int duration, int amplifier) {
        if (duration < 0 || duration > MAX_DURATION || amplifier < 0 || amplifier > MAX_AMPLIFIER)
            throw new IllegalArgumentException("Invalid serving effect restriction bounds");
    }
    synchronized void register(K owner, Rule<K> rule) {
        Objects.requireNonNull(owner, "Null effect provider owner"); Objects.requireNonNull(rule, "Null effect restriction rule");
        if (frozen) throw new IllegalStateException("Serving effect restrictions are frozen");
        if (rules.putIfAbsent(owner, rule) != null) throw new IllegalStateException("Duplicate serving effect provider " + owner);
    }
    synchronized void freeze() { frozen = true; }
    synchronized Optional<Selected<K>> restrict(K source, Selected<K> selected) {
        Objects.requireNonNull(source, "Null paid source ID"); Objects.requireNonNull(selected, "Null selected effect");
        frozen = true;
        // Take simultaneous minima each round: a cap from one rule can activate another rule.
        // Do not allow individually admissible but pathologically interacting rules to stall a tick.
        for (int round = 0; round < 64; round++) {
            int duration = selected.duration(), amplifier = selected.amplifier();
            boolean suppressed = false;
            for (var entry : rules.entrySet()) {
                Optional<Selected<K>> reduced = apply(entry.getValue(), entry.getKey(), source, selected);
                if (reduced.isEmpty()) { suppressed = true; continue; }
                var own = reduced.get();
                if (!own.equals(selected) && !reduced.equals(apply(entry.getValue(), entry.getKey(), source, own))) {
                    throw new IllegalStateException("Non-idempotent serving effect restriction provider " + entry.getKey());
                }
                duration = Math.min(duration, own.duration());
                amplifier = Math.min(amplifier, own.amplifier());
            }
            if (suppressed) return Optional.empty();
            if (duration == selected.duration() && amplifier == selected.amplifier()) return Optional.of(selected);
            selected = new Selected<>(selected.id(), duration, amplifier);
        }
        return Optional.empty();
    }
    private Optional<Selected<K>> apply(Rule<K> rule, K owner, K source, Selected<K> selected) {
        Bounds bounds = Objects.requireNonNull(rule.restrict(source, selected), "Null effect restriction from " + owner);
        if (bounds.suppress() || bounds.maxDuration() == 0) return Optional.empty();
        return Optional.of(new Selected<>(selected.id(), Math.min(selected.duration(), bounds.maxDuration()),
                Math.min(selected.amplifier(), bounds.maxAmplifier())));
    }
}
