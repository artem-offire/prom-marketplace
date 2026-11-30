package ua.marketplace.advertising.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Статистика кампанії; from і to включно, null означає без обмеження. CTR у відсотках. */
public record CampaignStatsDto(Long campaignId, LocalDate from, LocalDate to, long impressions, long clicks,
                               long paidClicks, BigDecimal ctr, BigDecimal spend) {
}
