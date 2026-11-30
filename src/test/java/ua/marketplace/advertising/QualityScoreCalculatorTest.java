package ua.marketplace.advertising;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class QualityScoreCalculatorTest {

    @ParameterizedTest
    @CsvSource({
        "0, 0, 0.50",
        "10, 100, 1.00",
        "0, 10000, 0.10",
        "1, 100, 0.33",
        "2, 150, 0.38",
        "0, 200, 0.10"
    })
    void scoreIsClampedAndRounded(long clicks, long impressions, String expected) {
        assertThat(QualityScoreCalculator.score(clicks, impressions)).isEqualByComparingTo(expected);
        assertThat(QualityScoreCalculator.score(clicks, impressions).scale()).isEqualTo(2);
    }
}
