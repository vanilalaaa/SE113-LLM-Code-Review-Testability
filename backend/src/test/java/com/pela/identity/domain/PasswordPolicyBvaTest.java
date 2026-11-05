package com.pela.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.CsvSource;

/** EP + BVA cho Auth.Register.Validate (độ dài tối thiểu 8; chữ hoa, chữ thường, chữ số). */
class PasswordPolicyBvaTest {

    private static final String LENGTH = "must be at least 8 characters";
    private static final String UPPER = "must contain an uppercase letter";
    private static final String LOWER = "must contain a lowercase letter";
    private static final String DIGIT = "must contain a digit";

    private static String message(String code) {
        return switch (code) {
            case "LENGTH" -> LENGTH;
            case "UPPER" -> UPPER;
            case "LOWER" -> LOWER;
            case "DIGIT" -> DIGIT;
            default -> throw new IllegalArgumentException("Unknown violation code: " + code);
        };
    }

    private static List<String> messages(String codes) {
        if (codes == null || codes.isBlank()) {
            return List.of();
        }
        return Arrays.stream(codes.split("\\|")).map(PasswordPolicyBvaTest::message).toList();
    }

    @Test
    void reportsAllViolationsForNull() {
        assertThat(PasswordPolicy.violations(null)).containsExactly(LENGTH, UPPER, LOWER, DIGIT);
    }

    @Test
    void reportsAllViolationsForEmpty() {
        assertThat(PasswordPolicy.violations("")).containsExactly(LENGTH, UPPER, LOWER, DIGIT);
    }

    @ParameterizedTest(name = "[{0}]")
    @CsvSource({
            "L1-PWD-3, Abcde12",
            "L1-PWD-6, Ab1"
    })
    void rejectsPasswordsShorterThanMinLength(String id, String password) {
        assertThat(PasswordPolicy.violations(password)).containsExactly(LENGTH);
    }

    @ParameterizedTest(name = "[{0}]")
    @CsvSource({
            "L1-PWD-4, Abcdef12",
            "L1-PWD-5, Abcdefg12"
    })
    void acceptsPasswordsAtAndAboveMinLength(String id, String password) {
        assertThat(PasswordPolicy.violations(password)).isEmpty();
    }

    @ParameterizedTest(name = "[{0}]")
    @CsvSource({
            "L1-PWD-7, abcdefg1, UPPER",
            "L1-PWD-8, ABCDEFG1, LOWER",
            "L1-PWD-9, Abcdefgh, DIGIT",
            "L1-PWD-10, abcdefgh, UPPER|DIGIT"
    })
    void reportsOnlyTheMissingCharacterClass(String id, String password, String missing) {
        assertThat(PasswordPolicy.violations(password)).containsExactlyElementsOf(messages(missing));
    }

    /** Dòng L3-API-* thuộc test API (RegisterPasswordApiIT), bị bỏ qua ở đây. */
    @ParameterizedTest(name = "[{0}]")
    @CsvFileSource(resources = "/se113/uyen/password_cases.csv", numLinesToSkip = 1)
    void violationsMatchCsv(String id, String password, String expectedViolations, int expectedHttp) {
        assumeFalse(id.startsWith("L3-API-"), "covered by RegisterPasswordApiIT");

        assertThat(PasswordPolicy.violations(password)).containsExactlyElementsOf(messages(expectedViolations));
    }
}
