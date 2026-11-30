package ua.marketplace.advertising;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ua.marketplace.advertising.dto.CampaignStatsDto;
import ua.marketplace.common.error.NotFoundException;
import ua.marketplace.common.money.Money;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
class CampaignStatsTest {

    private final CampaignStatsService statsService;
    private final AdImpressionRepository impressionRepo;
    private final AdClickRepository clickRepo;
    private final CampaignService campaignService;
    private final Clock clock;
    private final TestFixtures fx;

    CampaignStatsTest(CampaignStatsService statsService, AdImpressionRepository impressionRepo,
                      AdClickRepository clickRepo, CampaignService campaignService, Clock clock, TestFixtures fx) {
        this.statsService = statsService;
        this.impressionRepo = impressionRepo;
        this.clickRepo = clickRepo;
        this.campaignService = campaignService;
        this.clock = clock;
        this.fx = fx;
    }

    @Test
    void aggregatesImpressionsClicksCtrAndSpend() {
        Campaign c = campaign();
        Instant now = Instant.now(clock);
        List<UUID> impressions = impressions(c, 100, now);
        click(impressions.get(0), ClickStatus.CHARGED, "3.00", now);
        click(impressions.get(1), ClickStatus.CHARGED, "3.00", now);
        click(impressions.get(2), ClickStatus.CHARGED, "3.00", now);
        click(impressions.get(3), ClickStatus.UNCHARGED_NO_FUNDS, "0.00", now);
        click(impressions.get(4), ClickStatus.UNCHARGED_BUDGET, "0.00", now);
        click(impressions.get(0), ClickStatus.DUPLICATE, "0.00", now);

        CampaignStatsDto stats = statsService.stats(c.campaignId, null, null);

        assertThat(stats.impressions()).isEqualTo(100);
        assertThat(stats.clicks()).isEqualTo(5);
        assertThat(stats.paidClicks()).isEqualTo(3);
        assertThat(stats.ctr()).isEqualByComparingTo("5.00");
        assertThat(stats.spend()).isEqualByComparingTo("9.00");
    }

    @Test
    void noImpressionsGivesZeroCtr() {
        Campaign c = campaign();

        CampaignStatsDto stats = statsService.stats(c.campaignId, null, null);

        assertThat(stats.impressions()).isZero();
        assertThat(stats.ctr()).isEqualByComparingTo("0.00");
        assertThat(stats.spend()).isEqualByComparingTo("0.00");
    }

    @Test
    void periodFilterCountsOnlyEventsInsideDates() {
        Campaign c = campaign();
        LocalDate today = LocalDate.now(clock);
        Instant now = Instant.now(clock);
        Instant tenDaysAgo = today.minusDays(10).atStartOfDay(clock.getZone()).toInstant().plusSeconds(3600);
        List<UUID> old = impressions(c, 10, tenDaysAgo);
        click(old.get(0), ClickStatus.CHARGED, "2.00", tenDaysAgo);
        List<UUID> recent = impressions(c, 4, now);
        click(recent.get(0), ClickStatus.CHARGED, "3.00", now);

        CampaignStatsDto lastWeek = statsService.stats(c.campaignId, today.minusDays(7), today);
        CampaignStatsDto oldDay = statsService.stats(c.campaignId, today.minusDays(10), today.minusDays(10));

        assertThat(lastWeek.impressions()).isEqualTo(4);
        assertThat(lastWeek.clicks()).isEqualTo(1);
        assertThat(lastWeek.ctr()).isEqualByComparingTo("25.00");
        assertThat(lastWeek.spend()).isEqualByComparingTo("3.00");
        assertThat(oldDay.impressions()).isEqualTo(10);
        assertThat(oldDay.spend()).isEqualByComparingTo("2.00");
    }

    @Test
    void unknownCampaignIsNotFound() {
        assertThatThrownBy(() -> statsService.stats(999_999_999L, null, null))
            .isInstanceOf(NotFoundException.class);
    }

    @ParameterizedTest
    @CsvSource({"5, 100, 5.00", "0, 0, 0.00", "1, 3, 33.33", "2, 3, 66.67"})
    void ctrFormula(long clicks, long impressions, String expected) {
        assertThat(CampaignStatsCalculator.ctr(clicks, impressions)).isEqualByComparingTo(expected);
    }

    @Test
    void bidStatsShowDefaultQualityAndActualCpc() {
        Campaign c = campaign();
        Instant now = Instant.now(clock);
        long bidId = c.bidId;
        List<UUID> imps = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            imps.add(impressionRepo.save(new AdImpression(bidId, c.campaignId, c.productId, c.categoryId, 1,
                new BigDecimal("1.0000"), Money.of("1.12"), "s", now)).getId());
        }

        assertThat(statsService.bidStats(c.campaignId)).singleElement().satisfies(b -> {
            assertThat(b.qualityScore()).isEqualByComparingTo("0.50");
            assertThat(b.actualCpc()).isNull();
        });

        click(imps.get(0), ClickStatus.CHARGED, "1.12", now);
        click(imps.get(1), ClickStatus.CHARGED, "1.20", now);

        assertThat(statsService.bidStats(c.campaignId)).singleElement().satisfies(b -> {
            assertThat(b.paidClicks()).isEqualTo(2);
            assertThat(b.actualCpc()).isEqualByComparingTo("1.16");
            assertThat(b.bidAmount()).isEqualByComparingTo("3.00");
        });
    }

    private Campaign campaign() {
        long category = fx.freshCategory();
        long seller = fx.sellerWithPlan(PlanCode.START);
        long product = fx.createProduct(seller, category, "Стат-" + UUID.randomUUID(), "100.00");
        long campaignId = fx.createCampaign(seller, "100.00");
        fx.bid(campaignId, product, "3.00");
        long bidId = campaignService.listBids(campaignId).get(0).id();
        return new Campaign(campaignId, product, category, bidId);
    }

    private List<UUID> impressions(Campaign c, int n, Instant at) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ids.add(impressionRepo.save(new AdImpression(c.bidId, c.campaignId, c.productId, c.categoryId, 1,
                new BigDecimal("1.0000"), Money.of("3.00"), "s", at)).getId());
        }
        return ids;
    }

    private void click(UUID impression, ClickStatus status, String amount, Instant at) {
        clickRepo.save(new AdClick(impression, "s", Money.of(amount), status, null, at));
    }

    private record Campaign(long campaignId, long productId, long categoryId, long bidId) {
    }
}
