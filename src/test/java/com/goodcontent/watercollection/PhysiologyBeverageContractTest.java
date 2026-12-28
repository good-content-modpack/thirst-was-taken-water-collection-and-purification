package com.goodcontent.watercollection;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class PhysiologyBeverageContractTest {
    @Test void providerOwnsProfileAndPaidFractionButCoreAloneWritesDiet() throws Exception {
        String adapter = Files.readString(Path.of("src/main/java/com/goodcontent/watercollection/integration/PhysiologyBeverages.java"));
        String startup = Files.readString(Path.of("src/main/java/com/goodcontent/watercollection/WaterSurvival.java"));
        assertTrue(startup.contains("ModList.get().isLoaded(\"nutrition_and_metabolism\")"));
        assertTrue(startup.contains("PhysiologyLoaded.register()"));
        assertTrue(adapter.contains("BeverageProfiles.register("));
        assertTrue(adapter.contains("BeverageEvents.Profile event"));
        assertTrue(adapter.contains("BeverageEvents.Check event"));
        assertTrue(adapter.contains("BeverageEvents.Sip event"));
        assertTrue(adapter.contains("BeverageNutrition.fraction(event.from(), event.to()) == 0.0"));
        assertTrue(adapter.contains("BeverageSpiceDose.decode("));
        assertTrue(adapter.contains("CommittedDietIntake.commit("));
        assertFalse(adapter.contains("diet.setValue("));
        assertFalse(adapter.contains("diet.sync()"));
        assertTrue(adapter.contains("ConsumableProfiles.dietGains(event.player(), stack)"));
        assertTrue(adapter.contains("NativeCupOwnership.typedWholeCompletion("));
        assertTrue(adapter.contains("if (inspection.invalid()) return true;"));
        assertTrue(adapter.contains("NativeDrinkFacts.isCup(stack),"));
        assertTrue(adapter.contains("NativeCupIntake.suppressNativeNutrition(stack)"));
        assertTrue(adapter.contains("if (ownsCompleted(event.getStack())) event.setCanceled(true)"));
        assertFalse(adapter.contains("diet.consume("));
        assertFalse(adapter.contains("LivingEntityUseItemEvent"));
        assertFalse(adapter.contains("finishUsingItem("));
        assertFalse(adapter.contains("MetabolicMath.amplification("));
        assertTrue(adapter.contains("stack.is(Items.MILK_BUCKET)"));
        assertFalse(adapter.contains("MILK_BOTTLE"), "Bottles use normal Diet lookup, not bucket overrides");
    }

    @Test void onlyPaidCompletionReleasesCapturedSugarAndLogsBoundedFacts() throws Exception {
        String adapter = Files.readString(Path.of("src/main/java/com/goodcontent/watercollection/integration/PhysiologyBeverages.java"));
        assertTrue(adapter.contains("event.to() == 1.0"));
        assertTrue(adapter.contains("MetabolicStateStore.save(player)"));
        assertTrue(adapter.contains("if (MetabolicStateStore.get(event.player()).blackout) {\n            event.setCanceled(true);"));
        assertTrue(adapter.contains("RuntimeDiagnostics.playerEvent(event.player(), \"beverage.check\", \"vetoed\", \"blackout\")"));
        assertTrue(adapter.contains("if (state.blackout) {\n            RuntimeDiagnostics.playerEvent(player, \"beverage.release\", \"rejected\", \"blackout_defense\"); return;"));
        assertTrue(adapter.contains("ConsumableProfiles.servingSugar(stack, serving)"));
        assertFalse(adapter.contains("gains.putDouble(\"carbs\""));
        String sip = adapter.substring(adapter.indexOf("public static void sip("));
        assertFalse(sip.contains("servingSugar"));
        assertEquals(1, sip.split(java.util.regex.Pattern.quote("BeverageNutrition.award(nutrition.getDouble(SUGAR), event.from(), event.to())"), -1).length - 1,
                "Paid juice releases captured sugar once");
        assertTrue(adapter.contains("RuntimeDiagnostics.LOG.enabled(\"beverage\")"));
        assertFalse(adapter.contains("PlaytestLog.fields(\"nutrition\""));
        assertFalse(adapter.contains("PlaytestLog.fields(\"item\""));
    }
}
