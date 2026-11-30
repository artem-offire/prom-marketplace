package ua.marketplace.advertising;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** CTR = кліки / покази x 100, HALF_UP до 2 знаків; без показів 0.00. */
public final class CampaignStatsCalculator {

    private CampaignStatsCalculator() {
    }

    public static BigDecimal ctr(long clicks, long impressions) {
        if (impressions <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return BigDecimal.valueOf(clicks).multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(impressions), 2, RoundingMode.HALF_UP);
    }
}
