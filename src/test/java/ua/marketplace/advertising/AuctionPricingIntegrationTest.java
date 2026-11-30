package ua.marketplace.advertising;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import ua.marketplace.advertising.dto.PlacementDto;
import ua.marketplace.catalog.ProductService;
import ua.marketplace.common.money.Money;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
class AuctionPricingIntegrationTest {

    private final AdAuctionService auctionService;
    private final AdImpressionRepository impressionRepo;
    private final ClickChargingService clickService;
    private final QualityScoreService qualityScoreService;
    private final ProductService productService;
    private final TestFixtures fx;

    AuctionPricingIntegrationTest(AdAuctionService auctionService, AdImpressionRepository impressionRepo,
                                  ClickChargingService clickService, QualityScoreService qualityScoreService,
                                  ProductService productService, TestFixtures fx) {
        this.auctionService = auctionService;
        this.impressionRepo = impressionRepo;
        this.clickService = clickService;
        this.qualityScoreService = qualityScoreService;
        this.productService = productService;
        this.fx = fx;
    }

    @Test
    void impressionsStoreSecondPriceCpc() {
        long category = fx.freshCategory();
        long b = advertiser(category, "1.50", "0.90");
        long a = advertiser(category, "2.00", "0.50");
        long c = advertiser(category, "3.00", "0.30");

        List<PlacementDto> placements = auctionService.placements(category, 3, "s");

        assertThat(placements).extracting(PlacementDto::productId).containsExactly(b, a, c);
        assertThat(placements).extracting(p -> impressionRepo.findById(p.impressionId()).orElseThrow().getCpc())
            .containsExactly(Money.of("1.12"), Money.of("1.81"), Money.of("1.00"));
    }

    @Test
    void chargedClickUsesImpressionCpcAndUpdatesQualityScore() {
        long category = fx.freshCategory();
        long seller = fx.sellerWithPlan(PlanCode.START);
        fx.topUp(seller, "50.00");
        long product = fx.createProduct(seller, category, "Якість-" + UUID.randomUUID(), "100.00");
        fx.bid(fx.createCampaign(seller, "100.00"), product, "3.00");
        UUID impression = auctionService.placements(category, 1, "q").get(0).impressionId();

        clickService.registerClick(impression, "q");

        assertThat(fx.balance(seller)).isEqualTo(Money.of("49.00"));
        // 1 клік, 1 показ: ((1+1)/(1+50))/0.02 x 0.5 = 0.98
        assertThat(productService.getView(product).qualityScore()).isEqualByComparingTo("0.98");
        assertThat(qualityScoreService.recalculate(product)).isEqualByComparingTo("0.98");
    }

    private long advertiser(long category, String bid, String quality) {
        long seller = fx.sellerWithPlan(PlanCode.START);
        fx.topUp(seller, "100.00");
        long product = fx.createProduct(seller, category, "Аукціон-" + UUID.randomUUID(), "100.00");
        productService.updateQualityScore(product, new BigDecimal(quality));
        fx.bid(fx.createCampaign(seller, "100.00"), product, bid);
        return product;
    }
}
