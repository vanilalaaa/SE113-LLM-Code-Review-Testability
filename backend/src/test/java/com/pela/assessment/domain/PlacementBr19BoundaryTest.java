package com.pela.assessment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.shared.domain.CefrLevel;
import com.pela.shared.domain.assessment.AssessmentGrade;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Lab 1 TC-ONB-05..08 mức unit: xếp cấp BR-19 tại từng biên phần trăm (đúng n trên 100), bảng bậc như V16. */
class PlacementBr19BoundaryTest {

    @ParameterizedTest(name = "{0}: định hướng {1}, {2}% -> {3}")
    @CsvSource({
        "TC-ONB-05, B2, 79, A2", "TC-ONB-05, B2, 40, A2", "TC-ONB-05, B2, 39, A1",
        "TC-ONB-06, C1, 79, B1", "TC-ONB-06, C1, 54, B1", "TC-ONB-06, C1, 53, A2", "TC-ONB-06, C1, 27, A2",
        "TC-ONB-06, C1, 26, A1",
        "TC-ONB-07, C2, 80, C2", "TC-ONB-07, C2, 79, B2", "TC-ONB-07, C2, 60, B2", "TC-ONB-07, C2, 59, B1",
        "TC-ONB-07, C2, 40, B1", "TC-ONB-07, C2, 39, A2", "TC-ONB-07, C2, 20, A2", "TC-ONB-07, C2, 19, A1",
        "TC-ONB-08, A2, 79, A1", "TC-ONB-08, B1, 79, A1"})
    void placesByTier(String testCase, String oriented, int percent, String placed) {
        var placement = PlacementFallbackPolicy.place(CefrLevel.of(oriented),
                new AssessmentGrade(percent, 100, Map.of()), 80, PlacementFallbackPolicyTest.TIERS);

        assertThat(placement.level()).isEqualTo(CefrLevel.of(placed));
        assertThat(placement.passed()).isEqualTo(percent >= 80);
    }
}
