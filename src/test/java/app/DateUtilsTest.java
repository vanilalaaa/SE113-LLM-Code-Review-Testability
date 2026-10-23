package app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the DayInMonth / isLeapYear algorithm.
 * Demonstrates Statement & Branch coverage (Vy) and Boundary analysis (Uyen).
 */
class DateUtilsTest {

    // ---- isLeapYear: branch coverage of the 3 rules ----
    @ParameterizedTest
    @DisplayName("Leap years")
    @ValueSource(ints = {2000, 2400, 2024, 2020, 4})
    void leapYears(int year) {
        assertTrue(DateUtils.isLeapYear(year), year + " should be leap");
    }

    @ParameterizedTest
    @DisplayName("Non-leap years")
    @ValueSource(ints = {1900, 2100, 2023, 2019, 1})
    void nonLeapYears(int year) {
        assertFalse(DateUtils.isLeapYear(year), year + " should NOT be leap");
    }

    // ---- dayInMonth: one assertion per month length class ----
    @ParameterizedTest
    @CsvSource({
        "1,31", "3,31", "5,31", "7,31", "8,31", "10,31", "12,31",
        "4,30", "6,30", "9,30", "11,30"
    })
    void monthLengthsFixed(int month, int expected) {
        assertEquals(expected, DateUtils.dayInMonth(month, 2023));
    }

    @Test
    @DisplayName("February depends on leap year (BVA 28 vs 29)")
    void februaryLength() {
        assertEquals(29, DateUtils.dayInMonth(2, 2024));
        assertEquals(28, DateUtils.dayInMonth(2, 2023));
    }

    // ---- dayInMonth: invalid month boundaries 0 and 13 ----
    @ParameterizedTest
    @ValueSource(ints = {0, 13, -1, 100})
    void dayInMonthRejectsBadMonth(int month) {
        assertThrows(IllegalArgumentException.class, () -> DateUtils.dayInMonth(month, 2024));
    }
}
