package ua.marketplace.advertising;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** qs = clamp(((clicks + 1) / (impressions + 50)) / 0.02 x 0.5, 0.10, 1.00), scale 2 HALF_UP. */
public final class QualityScoreCalculator {

    public static final BigDecimal MIN = new BigDecimal("0.10");
    public static final BigDecimal MAX = new BigDecimal("1.00");
    private static final BigDecimal BASE_CTR = new BigDecimal("0.02");
    private static final BigDecimal WEIGHT = new BigDecimal("0.5");

    private QualityScoreCalculator() {
    }

    public static BigDecimal score(long clicks, long impressions) {
        BigDecimal ctr = BigDecimal.valueOf(clicks + 1)
            .divide(BigDecimal.valueOf(impressions + 50), MathContext.DECIMAL64);
        BigDecimal raw = ctr.divide(BASE_CTR, MathContext.DECIMAL64).multiply(WEIGHT);
        BigDecimal clamped = raw.max(MIN).min(MAX);
        return clamped.setScale(2, RoundingMode.HALF_UP);
    }
}
