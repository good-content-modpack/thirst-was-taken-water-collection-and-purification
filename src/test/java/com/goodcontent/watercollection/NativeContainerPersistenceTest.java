package com.goodcontent.watercollection;

import com.goodcontent.watercollection.integration.BeverageSpiceDose;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class NativeContainerPersistenceTest {
    private static final String CUP = "kaleidoscope_cookery:barley_tea";

    @Test void oneIndividuallyValidCupCanOverflowItsPlacementEnvelope() throws Exception {
        // The item tag fits inside a serialized stack at the structural limit, but
        // wrapping it as a FIFO entry adds depth. Check both ownership cases.
        CompoundTag original = stackAtDepthLimit(CUP);
        assertDoesNotThrow(() -> NativeDrinkFacts.validate(original));
        var empty = NativeCupQueue.unknown(0);
        assertTrue(empty.preflightAppend(CUP, true, () -> original).isEmpty());
        var fallback = empty.preflightAppend(CUP, false, () -> original).orElseThrow();
        assertEquals(0, empty.size());
        assertTrue(NativeCupQueue.load(roundTrip(fallback.save(CUP)), CUP).first().isEmpty());
    }

    @Test void claimantMustFitTheExactSingleCupEnvelopeBeforeProductionPublishesIt() {
        var ordinary = stack(CUP, 12);
        ordinary.getCompound("tag").put(NativeDrinkFacts.KEY, new CompoundTag());
        assertDoesNotThrow(() -> NativeDrinkFacts.validateClaimedCupTag(CUP, ordinary));
        var tooDeepForPlacement = stackAtDepthLimit(CUP);
        tooDeepForPlacement.getCompound("tag").put(NativeDrinkFacts.KEY, new CompoundTag());
        assertDoesNotThrow(() -> NativeDrinkFacts.validate(tooDeepForPlacement));
        assertThrows(IllegalArgumentException.class, () -> NativeDrinkFacts.validateClaimedCupTag(CUP, tooDeepForPlacement));
    }

    @Test void boundQueueRejectsRawNoncanonicalCountsAndMetadataBeforeItemDecode() {
        var valid = stack(CUP, 8);
        assertEquals(CUP, NativeDrinkFacts.requireOneStackTag(valid));
        var queue = NativeCupQueue.unknown(1).preflightAppend(CUP, true, () -> valid).orElseThrow().save(CUP);
        var stacked = queue.getList("queue", Tag.TAG_COMPOUND).getCompound(1).getCompound("stack");
        stacked.putInt("Count", 1);
        assertThrows(IllegalArgumentException.class, () -> NativeCupQueue.load(queue, CUP));
        stacked.putByte("Count", (byte) 1);
        stacked.putString("tag", "ignored by ItemStack.of");
        assertThrows(IllegalArgumentException.class, () -> NativeCupQueue.load(queue, CUP));
        stacked.put("tag", new CompoundTag());
        stacked.putInt("ForgeCaps", 7);
        assertThrows(IllegalArgumentException.class, () -> NativeCupQueue.load(queue, CUP));
    }

    @Test void receiptChecksEveryRawStackBeforeConstructingAnyItems() {
        var receipt = new CompoundTag();
        receipt.putInt("v", 1); receipt.putString("route", "teapot"); receipt.putString("output", CUP);
        receipt.putInt("yield", 2); receipt.putString("fluid", "minecraft:water"); receipt.putInt("millibuckets", 1000);
        receipt.putBoolean("unresolved", false);
        var base = stack("minecraft:water_bucket", 8);
        var input = stack("minecraft:wheat", 8);
        receipt.put("base", base);
        var rows = new net.minecraft.nbt.ListTag();
        var row = new CompoundTag(); row.putInt("slot", 0); row.put("stack", input); rows.add(row);
        receipt.put("inputs", rows);
        var tag = new CompoundTag(); tag.put(NativeDrinkFacts.KEY, receipt);
        base.putInt("Count", 1);
        assertTrue(NativeDrinkFacts.inspect(CUP, tag).invalid());
        base.putByte("Count", (byte) 1);
        input.putInt("Count", 257);
        assertTrue(NativeDrinkFacts.inspect(CUP, tag).invalid());
        input.putByte("Count", (byte) 1);
        input.putString("ForgeCaps", "not capability data");
        assertTrue(NativeDrinkFacts.inspect(CUP, tag).invalid());
    }

    @Test void unknownBaseVersionAndDifferentRouteNeverBecomePaidFacts() {
        var base = new CompoundTag();
        base.putInt("v", 1); base.putString("fluid", "minecraft:water"); base.putString("kind", "portable_pickup");
        base.putInt("millibuckets", 1000); base.put("source", stack("minecraft:water_bucket", 2));
        assertEquals(base, NativeDrinkProduction.knownBase("teapot", base));
        assertEquals(base, NativeDrinkProduction.teapotBaseForFluid(base, ResourceLocation.tryParse("minecraft:water")));
        assertTrue(NativeDrinkProduction.teapotBaseForFluid(base, ResourceLocation.tryParse("minecraft:milk")).isEmpty());
        assertTrue(NativeDrinkProduction.teapotBaseForFluid(base, null).isEmpty());
        assertTrue(NativeDrinkProduction.knownBase("stockpot", base).isEmpty());
        var unsupported = base.copy(); unsupported.putInt("v", 2);
        assertTrue(NativeDrinkProduction.knownBase("teapot", unsupported).isEmpty());
        assertEquals(2, unsupported.getInt("v"), "Reading an unsupported sidecar does not rewrite it");
        assertSame(unsupported, NativeDrinkProduction.teapotBaseForFluid(unsupported, null), "A future version stays opaque");
        unsupported.remove("v");
        assertTrue(NativeDrinkProduction.knownBase("teapot", unsupported).isEmpty());
        unsupported.putInt("v", 1); unsupported.getCompound("source").putInt("Count", 1);
        assertTrue(NativeDrinkProduction.knownBase("teapot", unsupported).isEmpty());
    }

    @Test void confirmedTeapotInsertNeedsNewExactFactsNotSameItemOldFacts() {
        CompoundTag first = stack("minecraft:wheat", 4), second = stack("minecraft:wheat", 5);
        var captured = NativeDrinkProduction.preflightPaidSlot(new CompoundTag(), 0, () -> first);
        assertEquals(captured, NativeDrinkProduction.installedTeapotInput(captured, () -> first.copy()));
        assertTrue(NativeDrinkProduction.installedTeapotInput(captured, () -> second).isEmpty());
        assertTrue(NativeDrinkProduction.installedTeapotInput(null, () -> fail("No new payment to reconstruct")).isEmpty());
        assertTrue(NativeDrinkProduction.installedTeapotInput(new CompoundTag(), () -> fail("Unrepresentable payment")).isEmpty());
        assertFalse(captured.isEmpty(), "A rejected or unsupported next source does not mutate the last snapshot");
    }

    @Test void secondLargeCupCannotDisplacePreviouslyPaidOriginal() throws Exception {
        CompoundTag first = stack(CUP, 35_000);
        CompoundTag second = stack(CUP, 36_000);
        var before = NativeCupQueue.unknown(0).preflightAppend(CUP, true, () -> first).orElseThrow();
        assertTrue(before.preflightAppend(CUP, true, () -> second).isEmpty());
        var fallback = before.preflightAppend(CUP, false, () -> second).orElseThrow();
        var rows = roundTrip(fallback.save(CUP)).getList("queue", Tag.TAG_COMPOUND);
        assertEquals(2, rows.size());
        assertEquals(first, rows.getCompound(0).getCompound("stack"));
        assertTrue(rows.getCompound(1).getBoolean("unknown"));
        assertEquals(1, before.size());
    }

    @Test void rejectsUnclaimedAdditionWhenEvenUnknownWouldOverflow() {
        // Read the cap using the real encoder, so the test doesn't rely on NBT
        // key/header sizes. A fitting row at the cap cannot fit one more row.
        var empty = NativeCupQueue.unknown(0);
        int fitting = 65_000, tooLarge = 65_536;
        while (tooLarge - fitting > 1) {
            int middle = (fitting + tooLarge) / 2;
            if (empty.preflightAppend(CUP, true, () -> stack(CUP, middle)).isPresent()) fitting = middle;
            else tooLarge = middle;
        }
        int limit = fitting;
        var full = empty.preflightAppend(CUP, true, () -> stack(CUP, limit)).orElseThrow();
        assertTrue(full.preflightAppend(CUP, false, () -> stack(CUP, 20)).isEmpty());
        assertEquals(1, full.size());
    }

    @Test void stockpotManualAndCardOverflowLeaveOnlyPersistableFacts() throws Exception {
        CompoundTag first = stack("minecraft:carrot", 35_000);
        CompoundTag second = stack("minecraft:potato", 35_000);
        assertDoesNotThrow(() -> NativeDrinkFacts.validate(second));
        CompoundTag before = NativeDrinkProduction.preflightPaidSlot(new CompoundTag(), 0, () -> first);
        CompoundTag manual = NativeDrinkProduction.preflightPaidSlot(before, 1, () -> second);
        assertNotSame(before, manual);
        assertEquals(before, roundTrip(NativeDrinkFacts.bounded(manual)));
        assertEquals(first, manual.getCompound("0"));
        assertFalse(manual.contains("1"));

        CompoundTag payment = new CompoundTag();
        payment.put("0", first);
        payment.put("1", second);
        assertTrue(NativeCardPaidInputs.boundedPayment(payment).isEmpty());
        payment.remove("0");
        assertEquals(payment, NativeCardPaidInputs.boundedPayment(payment));
        assertEquals(before, NativeCardPaidInputs.mergePayment(before, payment));
        assertFalse(before.contains("1"));
    }

    @Test void teapotIngredientAtStackDepthLimitCannotBreakTheBlockSave() throws Exception {
        CompoundTag source = stackAtDepthLimit("minecraft:wheat");
        assertDoesNotThrow(() -> NativeDrinkFacts.validate(source));
        CompoundTag unresolved = NativeDrinkProduction.preflightPaidSlot(new CompoundTag(), 0, () -> source);
        assertTrue(roundTrip(NativeDrinkFacts.bounded(unresolved)).isEmpty());
        CompoundTag ordinary = stack("minecraft:wheat", 8);
        CompoundTag accepted = NativeDrinkProduction.preflightPaidSlot(new CompoundTag(), 0, () -> ordinary);
        assertEquals(ordinary, roundTrip(accepted).getCompound("0"));
    }

    @Test void malformedTypedQueueIsQuarantinedWithoutGrowingOnRepeatSaves() throws Exception {
        var rejected = net.minecraft.nbt.StringTag.valueOf("wrong saved type");
        var quarantine = NativeCupBlockEntity.quarantine("invalid FIFO", rejected);
        assertEquals(rejected, quarantine.get("claimed"));
        for (int i = 0; i < 32; i++) {
            var reopened = NativeCupBlockEntity.readQuarantine(roundTrip(quarantine));
            assertEquals(quarantine, reopened);
            quarantine = reopened;
        }
        var tooLarge = NativeCupBlockEntity.quarantine("over budget", stackAtDepthLimit(CUP));
        assertFalse(tooLarge.contains("claimed"));
        assertEquals("outside persistence bounds", tooLarge.getString("claimed_reason"));
    }

    @Test void fifoForDifferentFilledCountCannotBecomeHealthyAfterDecode() {
        var saved = NativeCupQueue.unknown(2).save(CUP);
        assertDoesNotThrow(() -> NativeCupQueue.load(saved, CUP, 2));
        assertThrows(IllegalArgumentException.class, () -> NativeCupQueue.load(saved, CUP, 1));
        assertThrows(IllegalArgumentException.class, () -> NativeCupQueue.load(saved, CUP, 3));
    }

    @Test void persistedStockpotDropsOnlyInvalidSlotKeysWithoutChangingOriginal() {
        var saved = new CompoundTag(); var stack = stack("minecraft:carrot", 2);
        var invalidKeys = java.util.List.of("-1", "01", "alpha", "9", "8");
        for (String key : invalidKeys) saved.put(key, stack.copy());
        saved.putString("1", "wrong type");
        saved.put("0", stack);
        var clean = NativeDrinkProduction.readPaidSlots(saved, 8);
        assertEquals(java.util.Set.of("0"), clean.getAllKeys());
        assertEquals(stack, clean.getCompound("0"));
        assertEquals(7, saved.size());
    }

    @Test void rejectsCountOverridesInsteadOfMintingExtraPlacedCups() {
        CompoundTag overrides = new CompoundTag();
        assertTrue(NativeDrinkFacts.singleCupPlacementCounts(overrides, "total", "filled"));
        overrides.putString("total", "1");
        overrides.putString("filled", "1");
        assertTrue(NativeDrinkFacts.singleCupPlacementCounts(overrides, "total", "filled"));
        overrides.putString("total", "2");
        assertFalse(NativeDrinkFacts.singleCupPlacementCounts(overrides, "total", "filled"));
        overrides.putString("total", "1");
        overrides.putString("filled", "0");
        assertFalse(NativeDrinkFacts.singleCupPlacementCounts(overrides, "total", "filled"));
    }

    @Test void sameCountReplacementCannotEstablishExactCupPayment() {
        var expected = stack(CUP, 10);
        assertTrue(NativePlacedCups.matchesPaidHand(expected, expected.copy()));
        assertFalse(NativePlacedCups.matchesPaidHand(expected, stack("minecraft:carrot", 10)));
        assertFalse(NativePlacedCups.matchesPaidHand(expected, stack(CUP, 11)));
        assertFalse(NativePlacedCups.matchesPaidHand(expected, null));
        assertTrue(NativePlacedCups.matchesPaidHand(null, null)); // final direct cup transfers from an empty hand
        assertFalse(NativePlacedCups.matchesPaidHand(null, stack(CUP, 10)));
    }

    @Test void malformedCupClaimsNeverLookLikeUntaggedCups() {
        assertFalse(NativeDrinkFacts.inspect(CUP, null).invalid());
        CompoundTag tag = new CompoundTag();
        tag.putString(NativeDrinkFacts.KEY, "not a receipt");
        assertTrue(NativeDrinkFacts.inspect(CUP, tag).invalid());
        assertFalse(NativeDrinkFacts.inspect("minecraft:carrot", tag).invalid());
        tag.put(NativeDrinkFacts.KEY, new CompoundTag());
        assertTrue(NativeDrinkFacts.inspect(CUP, tag).invalid());
    }

    @Test void beverageReadRejectsIncompleteAndOverflowingSpiceDoseBeforePayment() {
        CompoundTag payload = new BeverageServing("minecraft:milk_bucket", 2, 1,
                new CompoundTag(), java.util.List.of(), "none").save();
        assertNotNull(BeverageServing.read(payload));
        CompoundTag gains = new CompoundTag();
        payload.getCompound("nutrition").put("diet", gains);
        gains.putDouble(BeverageSpiceDose.MANTISSA, 1);
        assertNull(BeverageServing.read(payload));
        gains.putDouble(BeverageSpiceDose.EXPONENT, 1);
        assertNull(BeverageServing.read(payload));
        double overPaymentLimit = BeverageSpiceDose.MAX_PAYABLE_UNITS + 1;
        gains.putDouble(BeverageSpiceDose.MANTISSA, BeverageSpiceDose.mantissa(overPaymentLimit));
        gains.putDouble(BeverageSpiceDose.EXPONENT, BeverageSpiceDose.exponent(overPaymentLimit));
        assertNull(BeverageServing.read(payload)); // finite, but not payable by the consumer API
        gains.putDouble(BeverageSpiceDose.MANTISSA, BeverageSpiceDose.mantissa(3));
        gains.putDouble(BeverageSpiceDose.EXPONENT, BeverageSpiceDose.exponent(3));
        assertNotNull(BeverageServing.read(payload));
    }

    @Test void claimedNativeNutritionRequiresExplicitDoseAndOnlyCanonicalGroups() {
        var profile = new CompoundTag();
        profile.putString("vector_type", "canonical_five");
        profile.putString("item", CUP);
        profile.putBoolean("edible", false);
        profile.putDouble("sugar", 0);
        profile.putDouble("alcohol", 0);
        var diet = new CompoundTag();
        profile.put("diet", diet);
        assertFalse(BeverageServing.validNativeNutrition(profile));
        diet.putDouble(BeverageSpiceDose.MANTISSA, 0);
        assertFalse(BeverageServing.validNativeNutrition(profile));
        diet.putDouble(BeverageSpiceDose.EXPONENT, 0);
        assertTrue(BeverageServing.validNativeNutrition(profile));
        diet.putDouble("grains", .1);
        assertTrue(BeverageServing.validNativeNutrition(profile));
        diet.putDouble("grain", .1);
        assertFalse(BeverageServing.validNativeNutrition(profile));
    }

    private static CompoundTag stackAtDepthLimit(String id) {
        CompoundTag original = stack(id, 10);
        CompoundTag nested = original.getCompound("tag");
        for (int i = 0; i < 22; i++) {
            CompoundTag child = new CompoundTag();
            nested.put("next", child);
            nested = child;
        }
        nested.putBoolean("present", true);
        return original;
    }

    private static CompoundTag stack(String id, int payload) {
        CompoundTag stack = new CompoundTag();
        stack.putString("id", id);
        stack.putByte("Count", (byte)1);
        CompoundTag tag = new CompoundTag();
        tag.putString("payload", "x".repeat(payload));
        stack.put("tag", tag);
        return stack;
    }

    private static CompoundTag roundTrip(CompoundTag tag) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) { NbtIo.write(tag, output); }
        try (var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) { return NbtIo.read(input); }
    }
}
