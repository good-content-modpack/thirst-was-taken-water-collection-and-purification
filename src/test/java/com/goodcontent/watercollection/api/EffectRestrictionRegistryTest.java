package com.goodcontent.watercollection.api;

import org.junit.jupiter.api.Test;

final class EffectRestrictionRegistryTest {
    @Test void allPureRestrictionContracts() { EffectRestrictionControls.main(new String[0]); }

    @Test void individuallyIdempotentConditionalRulesCanInteractInEitherOrder() {
        var duration = (EffectRestrictionRegistry.Rule<String>) (s, e) -> new EffectRestrictionRegistry.Bounds(false, 500, 31);
        var amplifier = (EffectRestrictionRegistry.Rule<String>) (s, e) -> new EffectRestrictionRegistry.Bounds(false, 1200, e.duration() <= 500 ? 0 : 31);
        for (boolean reversed : new boolean[]{false, true}) {
            var registry = new EffectRestrictionRegistry<String>();
            registry.register("first", reversed ? amplifier : duration);
            registry.register("second", reversed ? duration : amplifier);
            var result = registry.restrict("tea", new EffectRestrictionRegistry.Selected<>("speed", 1200, 2)).orElseThrow();
            org.junit.jupiter.api.Assertions.assertEquals(new EffectRestrictionRegistry.Selected<>("speed", 500, 0), result);
            org.junit.jupiter.api.Assertions.assertEquals(result, registry.restrict("tea", result).orElseThrow());
        }
    }

    @Test void pathologicalInteractingMinimaFailClosedWithoutUnboundedWork() {
        var registry = new EffectRestrictionRegistry<String>();
        registry.register("even", (source, e) -> new EffectRestrictionRegistry.Bounds(false,
                e.duration() - (e.duration() % 2 == 0 ? 1 : 0), 31));
        registry.register("odd", (source, e) -> new EffectRestrictionRegistry.Bounds(false,
                e.duration() - (e.duration() % 2 == 1 ? 1 : 0), 31));
        org.junit.jupiter.api.Assertions.assertTrue(registry.restrict("tea",
                new EffectRestrictionRegistry.Selected<>("speed", 1200, 2)).isEmpty());
    }
}
