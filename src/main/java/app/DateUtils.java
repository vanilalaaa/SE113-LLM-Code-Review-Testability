package app;

/**
 * Core date-checking algorithm for the SE113 mini app.
 *
 * <p>Contains the two functions the labs target:
 * <ul>
 *   <li>{@link #dayInMonth(int, int)} — "DayInMonth" (Lab2/Lab3)</li>
 *   <li>{@link #checkDate(int, int, int)} — "CheckDate" (Lab2/Lab3)</li>
 * </ul>
 *
 * <p>The code is written with explicit, independent branches so that
 * statement / branch coverage (Vy), data-flow def-use paths (Thinh) and
 * mutation testing (Van) are all meaningful on it.
 */
public final class DateUtils {

    private DateUtils() { }

    public static final int MIN_YEAR = 1;
    public static final int MAX_YEAR = 9999;

    /** Leap-year rule (Gregorian): divisible by 4, except centuries not divisible by 400. */
    public static boolean isLeapYear(int year) {
        if (year % 400 == 0) {
            return true;
        }
        if (year % 100 == 0) {
            return false;
        }
        return year % 4 == 0;
    }

    /**
     * Number of days in {@code month} of {@code year}.
     *
     * @param month 1..12
     * @param year  calendar year (affects February)
     * @return 28, 29, 30 or 31
     * @throws IllegalArgumentException if month is not in 1..12
     */
    public static int dayInMonth(int month, int year) {
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException("Month out of range: " + month);
        }
        switch (month) {
            case 1:  // Jan
            case 3:  // Mar
            case 5:  // May
            case 7:  // Jul
            case 8:  // Aug
            case 10: // Oct
            case 12: // Dec
                return 31;
            case 4:  // Apr
            case 6:  // Jun
            case 9:  // Sep
            case 11: // Nov
                return 30;
            case 2:  // Feb
                return isLeapYear(year) ? 29 : 28;
            default:
                // Unreachable because of the guard above; kept for defensiveness.
                throw new IllegalStateException("Unexpected month: " + month);
        }
    }

    /**
     * True if (day, month, year) is a valid calendar date.
     *
     * @param day   day of month (>= 1)
     * @param month 1..12
     * @param year  {@value #MIN_YEAR}..{@value #MAX_YEAR}
     */
    public static boolean checkDate(int day, int month, int year) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            return false;
        }
        if (month < 1 || month > 12) {
            return false;
        }
        if (day < 1) {
            return false;
        }
        return day <= dayInMonth(month, year);
    }
}
