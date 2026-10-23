package app;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for CheckDate — designed with Equivalence Partitioning + Boundary
 * Value Analysis (Uyen, Lab1) and giving full branch coverage of checkDate (Vy).
 *
 * Partitions covered: valid date, day below/above month length, invalid month,
 * year below/above range, and the leap-day boundary 29 Feb.
 */
class CheckDateTest {

    @ParameterizedTest(name = "{0}/{1}/{2} -> {3}")
    @DisplayName("CheckDate equivalence classes + boundaries")
    @CsvSource({
        // valid representatives
        "15, 6, 2023, true",
        "1,  1, 2023, true",     // lower boundary day
        "31, 1, 2023, true",     // upper boundary 31-day month
        "30, 4, 2023, true",     // upper boundary 30-day month
        "29, 2, 2024, true",     // leap-day valid
        "28, 2, 2023, true",     // non-leap Feb upper boundary
        // invalid day
        "0,  6, 2023, false",    // day below 1
        "31, 4, 2023, false",    // day above 30-day month
        "29, 2, 2023, false",    // 29 Feb on non-leap year
        "32, 1, 2023, false",    // day above 31
        // invalid month
        "10, 0,  2023, false",   // month below 1
        "10, 13, 2023, false",   // month above 12
        // invalid year (boundaries of 1..9999)
        "10, 6, 0,    false",    // year below min
        "10, 6, 10000,false",    // year above max
        "10, 6, 1,    true",     // min year valid
        "10, 6, 9999, true"      // max year valid
    })
    void checkDate(int day, int month, int year, boolean expected) {
        assertEquals(expected, DateUtils.checkDate(day, month, year));
    }
}
