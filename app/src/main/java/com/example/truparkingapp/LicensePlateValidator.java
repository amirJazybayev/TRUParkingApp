package com.example.truparkingapp;

import java.util.Locale;

public final class LicensePlateValidator {

    private LicensePlateValidator() {
    }

    public static String normalize(String plate) {

        if (plate == null) {
            return "";
        }

        return plate.trim()
                .toUpperCase(Locale.ROOT)
                .replaceAll("\\s+", " ");
    }

    public static boolean isValid(String plate) {

        String normalized = normalize(plate);

        if (!normalized.matches("[A-Z0-9 -]+")) {
            return false;
        }

        String compact = normalized
                .replace(" ", "")
                .replace("-", "");

        return compact.length() >= 2
                && compact.length() <= 8
                && normalized.length() <= 12;
    }
}
