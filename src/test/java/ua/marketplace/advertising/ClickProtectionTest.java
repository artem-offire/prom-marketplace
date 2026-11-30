package ua.marketplace.advertising;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ua.marketplace.advertising.dto.ClickResponse;
import ua.marketplace.common.money.Money;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
class ClickProtectionTest {

    private final AdAuctionService auctionService;
    private final ClickChargingService clickService;
    private final AdImpressionRepository impressionRepo;
    private final TestFixtures fx;

    ClickProtectionTest(AdAuctionService auctionService, ClickChargingService clickService,
                        AdImpressionRepository impressionRepo, TestFixtures fx) {
        this.auctionService = auctionService;
        this.clickService = clickService;
        this.impressionRepo = impressionRepo;
        this.fx = fx;
    }

    @Test
    void repeatClickWithinTtlIsDuplicateAndFree() {
        Setup s = setup();
        AdImpression imp = impressionRepo.findById(s.impression).orElseThrow();

        ClickResponse first = clickService.registerClick(s.impression, "sess", imp.getShownAt().plusSeconds(60));
        ClickResponse second = clickService.registerClick(s.impression, "sess",
            imp.getShownAt().plus(Duration.ofMinutes(29)));

        assertThat(first.status()).isEqualTo(ClickStatus.CHARGED);
        assertThat(second.status()).isEqualTo(ClickStatus.DUPLICATE);
        assertThat(second.chargedAmount()).isEqualByComparingTo("0.00");
        assertThat(fx.balance(s.seller)).isEqualTo(Money.of("99.00"));
    }

    @Test
    void clickAfterTtlIsExpiredAndNotCharged() {
        Setup s = setup();
        AdImpression imp = impressionRepo.findById(s.impression).orElseThrow();

        ClickResponse late = clickService.registerClick(s.impression, "sess",
            imp.getShownAt().plus(Duration.ofMinutes(31)));

        assertThat(late.status()).isEqualTo(ClickStatus.EXPIRED);
        assertThat(late.chargedAmount()).isEqualByComparingTo("0.00");
        assertThat(fx.balance(s.seller)).isEqualTo(Money.of("100.00"));
    }

    @Test
    void clickExactlyAtTtlIsStillAccepted() {
        Setup s = setup();
        AdImpression imp = impressionRepo.findById(s.impression).orElseThrow();

        ClickResponse click = clickService.registerClick(s.impression, "sess",
            imp.getShownAt().plus(Duration.ofMinutes(30)));

        assertThat(click.status()).isEqualTo(ClickStatus.CHARGED);
    }

    private Setup setup() {
        long category = fx.freshCategory();
        long seller = fx.sellerWithPlan(PlanCode.START);
        fx.topUp(seller, "100.00");
        long product = fx.createProduct(seller, category, "Захист-" + UUID.randomUUID(), "100.00");
        fx.bid(fx.createCampaign(seller, "100.00"), product, "3.00");
        UUID impression = auctionService.placements(category, 1, "sess").get(0).impressionId();
        return new Setup(seller, impression);
    }

    private record Setup(long seller, UUID impression) {
    }
}
