package com.neirah.servicedesk.common;

import java.util.Locale;

/** One place for cleaning contact data, used before saving and before duplicate checks. */
public final class Contacts {
    private Contacts() {}

    public static String email(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return raw.strip().toLowerCase(Locale.ROOT);
    }

    /** Converts to +<country><number>. A leading single 0 is treated as a Sri Lankan number. */
    public static String phone(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.strip();
        if (!value.matches("\\+?[0-9 ()\\-.]+")) throw invalidPhone();
        boolean plus = value.startsWith("+");
        String digits = value.replaceAll("[^0-9]", "");
        if (!plus && digits.startsWith("00")) digits = digits.substring(2);
        else if (!plus && digits.startsWith("0")) digits = "94" + digits.substring(1);
        if (digits.length() < 9 || digits.length() > 15) throw invalidPhone();
        return "+" + digits;
    }

    private static ApiException invalidPhone() {
        return ApiException.badRequest("INVALID_PHONE", "Enter a valid phone number, for example 077 123 4567");
    }
}
