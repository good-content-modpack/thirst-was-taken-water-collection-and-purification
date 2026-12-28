package com.goodcontent.watercollection;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

/** Common wire-safe fields for the two authored beverage tables. */
final class CatalogueFields {
    private CatalogueFields() {}

    static int integer(JsonObject row, String key) {
        var value = row.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected an authored integer for " + key);
        }
        try { return value.getAsBigDecimal().intValueExact(); }
        catch (ArithmeticException | NumberFormatException invalid) {
            throw new IllegalArgumentException("Expected an in-range integer for " + key, invalid);
        }
    }

    static String id(String value) {
        var location = value.length() <= 128 ? ResourceLocation.tryParse(value) : null;
        if (location == null || location.getPath().isEmpty() || !location.toString().equals(value)) {
            throw new IllegalArgumentException("Expected an explicitly namespaced bounded ID: " + value);
        }
        return value;
    }
}
