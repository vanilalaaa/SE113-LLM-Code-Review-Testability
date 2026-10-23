package app;

/**
 * Input-validation layer for the GUI / CLI (Lab1: "validation input" test cases).
 * Separated from {@link DateUtils} so the pure algorithm stays easy to unit-test
 * and the validation paths can be exercised independently.
 */
public final class InputValidator {

    private InputValidator() { }

    /** Thrown when a raw user input cannot be interpreted as a positive integer. */
    public static class ValidationException extends RuntimeException {
        public ValidationException(String message) {
            super(message);
        }
    }

    /**
     * Parse a raw text field into an int, with friendly messages.
     *
     * @param raw   raw text (may be null / blank)
     * @param field field name used in the error message
     * @throws ValidationException if empty or not a number
     */
    public static int parseInt(String raw, String field) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new ValidationException(field + " is required");
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new ValidationException(field + " must be a whole number");
        }
    }

    /**
     * Validate a date entered as three strings and return a human-readable verdict.
     * Combines the validation layer (Lab1) with the core algorithm (Lab2).
     */
    public static String validateDate(String dayStr, String monthStr, String yearStr) {
        int day = parseInt(dayStr, "Day");
        int month = parseInt(monthStr, "Month");
        int year = parseInt(yearStr, "Year");
        if (DateUtils.checkDate(day, month, year)) {
            return String.format("%02d/%02d/%04d is a VALID date", day, month, year);
        }
        return String.format("%s/%s/%s is an INVALID date", dayStr.trim(), monthStr.trim(), yearStr.trim());
    }
}
