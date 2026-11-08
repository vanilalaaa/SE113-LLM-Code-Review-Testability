package com.pela.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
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
    @DisplayName("[TC-AUTH-02] null")
    void reportsAllViolationsForNull() {
        assertThat(PasswordPolicy.violations(null)).containsExactly(LENGTH, UPPER, LOWER, DIGIT);
    }

    @Test
    @DisplayName("[TC-AUTH-02] empty")
    void reportsAllViolationsForEmpty() {
        assertThat(PasswordPolicy.violations("")).containsExactly(LENGTH, UPPER, LOWER, DIGIT);
    }

    @ParameterizedTest(name = "[{0}] {1}")
    @CsvSource({
            "TC-AUTH-02, Abcde12",
            "TC-AUTH-02, Ab1"
    })
    void rejectsPasswordsShorterThanMinLength(String id, String password) {
        assertThat(PasswordPolicy.violations(password)).containsExactly(LENGTH);
    }

    @ParameterizedTest(name = "[{0}] {1}")
    @CsvSource({
            "TC-AUTH-02, Abcdef12",
            "TC-AUTH-02, Abcdefg12"
    })
    void acceptsPasswordsAtAndAboveMinLength(String id, String password) {
        assertThat(PasswordPolicy.violations(password)).isEmpty();
    }

    @ParameterizedTest(name = "[{0}] {1}")
    @CsvSource({
            "TC-AUTH-03, abcdefg1, UPPER",
            "TC-AUTH-03, ABCDEFG1, LOWER",
            "TC-AUTH-03, Abcdefgh, DIGIT",
            "TC-AUTH-03, abcdefgh, UPPER|DIGIT"
    })
    void reportsOnlyTheMissingCharacterClass(String id, String password, String missing) {
        assertThat(PasswordPolicy.violations(password)).containsExactlyElementsOf(messages(missing));
    }

    /** Cả dòng 72 và 73 ký tự: PasswordPolicy không có giới hạn trên nên không có vi phạm. */
    @ParameterizedTest(name = "[{0}] {1}")
    @CsvFileSource(resources = "/se113/uyen/password_cases.csv", numLinesToSkip = 1)
    void violationsMatchCsv(String id, String password, String expectedViolations, int expectedHttp) {
        assertThat(PasswordPolicy.violations(password)).containsExactlyElementsOf(messages(expectedViolations));
    }
}
