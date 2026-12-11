package com.sciencebot.pos.products.internal.services;

/**
 * Builds in-store EAN-13 codes. The prefix {@code 200} belongs to the range GS1 reserves for restricted circulation
 * inside one store, so a generated code can never collide with a manufacturer's code printed on a package.
 * Layout: {@code 200} + 9-digit sequence + check digit.
 */
public final class BarcodeGenerator {

    public static final String PREFIX = "200";
    public static final long MAX_SEQUENCE = 999_999_999L;

    private static final int LENGTH = 13;

    private BarcodeGenerator() {
    }

    public static String build(long sequence) {
        if (sequence < 1 || sequence > MAX_SEQUENCE) {
            throw new IllegalArgumentException("Se agotó la numeración de códigos de barras internos");
        }
        String body = PREFIX + String.format("%09d", sequence);
        return body + checkDigit(body);
    }

    /** The sequence of a code with the in-store prefix and 13 digits, or 0 when the code is not of that shape. */
    public static long sequenceOf(String code) {
        if (code == null || code.length() != LENGTH || !code.startsWith(PREFIX) || !code.chars().allMatch(Character::isDigit)) {
            return 0;
        }
        return Long.parseLong(code.substring(PREFIX.length(), LENGTH - 1));
    }

    static int checkDigit(String twelveDigits) {
        int sum = 0;
        for (int i = 0; i < twelveDigits.length(); i++) {
            int digit = twelveDigits.charAt(i) - '0';
            sum += i % 2 == 0 ? digit : digit * 3;
        }
        return (10 - sum % 10) % 10;
    }
}
