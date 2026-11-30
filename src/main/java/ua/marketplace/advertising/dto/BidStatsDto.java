package ua.marketplace.advertising.dto;

import java.math.BigDecimal;

/** Ставка, показник якості товару і фактична середня ціна оплачених кліків (null, якщо кліків не було). */
public record BidStatsDto(Long bidId, Long productId, BigDecimal bidAmount, BigDecimal qualityScore,
                          long paidClicks, BigDecimal actualCpc) {
}
