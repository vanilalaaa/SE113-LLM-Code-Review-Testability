package app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validation-layer tests (Lab1 "validation input") and the def-use data-flow of
 * the parsed day/month/year through validateDate (Thinh, data-flow testing).
 */
class InputValidatorTest {

    @Test
    @DisplayName("Blank / null inputs are rejected")
    void blankRejected() {
        assertThrows(InputValidator.ValidationException.class, () -> InputValidator.parseInt(null, "Day"));
        assertThrows(InputValidator.ValidationException.class, () -> InputValidator.parseInt("", "Day"));
        assertThrows(InputValidator.ValidationException.class, () -> InputValidator.parseInt("   ", "Day"));
    }

    @Test
    @DisplayName("Non-numeric input is rejected")
    void nonNumericRejected() {
        InputValidator.ValidationException ex = assertThrows(
            InputValidator.ValidationException.class, () -> InputValidator.parseInt("1a", "Month"));
        assertTrue(ex.getMessage().contains("Month"));
    }

    @Test
    @DisplayName("Whitespace is trimmed and parsed")
    void trimsWhitespace() {
        assertEquals(7, InputValidator.parseInt("  7 ", "Day"));
    }

    @Test
    @DisplayName("validateDate reports VALID / INVALID end to end")
    void validateDateEndToEnd() {
        assertTrue(InputValidator.validateDate("29", "2", "2024").contains("VALID"));
        assertTrue(InputValidator.validateDate("29", "2", "2023").contains("INVALID"));
    }
}
