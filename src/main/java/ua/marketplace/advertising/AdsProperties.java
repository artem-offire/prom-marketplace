package ua.marketplace.advertising;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.ads")
public record AdsProperties(BigDecimal minDailyBudget, int defaultSlots, int maxSlots, Integer clickTtlMinutes) {

    /** Термін дії показу для кліка, хвилин (за замовчуванням 30). */
    public int clickTtl() {
        return clickTtlMinutes == null || clickTtlMinutes <= 0 ? 30 : clickTtlMinutes;
    }
}
