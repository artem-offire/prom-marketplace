package ua.marketplace.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import ua.marketplace.catalog.ProductService;
import ua.marketplace.catalog.ProductStatus;
import ua.marketplace.catalog.ProductView;
import ua.marketplace.common.money.Money;
import ua.marketplace.subscription.dto.SubscriptionDto;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
class SubscriptionExpiryTest {

    private final SubscriptionService subscriptionService;
    private final SubscriptionRepository subscriptionRepo;
    private final ProductService productService;
    private final TestFixtures fx;

    SubscriptionExpiryTest(SubscriptionService subscriptionService, SubscriptionRepository subscriptionRepo,
                           ProductService productService, TestFixtures fx) {
        this.subscriptionService = subscriptionService;
        this.subscriptionRepo = subscriptionRepo;
        this.productService = productService;
        this.fx = fx;
    }

    @Test
    void expiredSubscriptionFallsBackToFreeAndHidesNewestProductsOverLimit() {
        long s = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 70; i++) {
            ids.add(fx.createProduct(s, category, "Товар " + i, "10.00"));
        }
        SubscriptionDto start = subscriptionService.getActive(s);

        int processed = subscriptionService.expireDue(s, start.endDate().plusDays(1));

        assertThat(processed).isEqualTo(1);
        SubscriptionDto active = subscriptionService.getActive(s);
        assertThat(active.planCode()).isEqualTo(PlanCode.FREE);
        assertThat(subscriptionRepo.findById(start.id()).orElseThrow().getStatus())
            .isEqualTo(SubscriptionStatus.EXPIRED);

        List<ProductView> views = new ArrayList<>(productService.findViews(ids));
        views.sort(Comparator.comparing(ProductView::id).reversed());
        assertThat(views.subList(0, 20)).allSatisfy(v -> assertThat(v.status()).isEqualTo(ProductStatus.HIDDEN));
        assertThat(views.subList(20, 70)).allSatisfy(v -> assertThat(v.status()).isEqualTo(ProductStatus.ACTIVE));
    }

    @Test
    void secondRunChangesNothing() {
        long s = fx.sellerWithPlan(PlanCode.START);
        SubscriptionDto start = subscriptionService.getActive(s);

        assertThat(subscriptionService.expireDue(s, start.endDate().plusDays(1))).isEqualTo(1);
        assertThat(subscriptionService.expireDue(s, start.endDate().plusDays(1))).isZero();

        assertThat(subscriptionRepo.findBySellerId(s)).hasSize(3);
        assertThat(subscriptionService.getActive(s).planCode()).isEqualTo(PlanCode.FREE);
    }

    @Test
    void notYetEndedSubscriptionStaysActive() {
        long s = fx.sellerWithPlan(PlanCode.START);
        SubscriptionDto start = subscriptionService.getActive(s);

        assertThat(subscriptionService.expireDue(s, start.endDate())).isZero();
        assertThat(subscriptionService.getActive(s).planCode()).isEqualTo(PlanCode.START);
    }

    @Test
    void scheduledDowngradeIsAppliedAtPeriodEndWhenBalanceAllows() {
        long s = fx.sellerWithPlan(PlanCode.PRO);
        subscriptionService.changePlan(s, PlanCode.START, BillingPeriod.MONTHLY);
        fx.topUp(s, "990.00");
        SubscriptionDto pro = subscriptionService.getActive(s);

        subscriptionService.expireDue(s, pro.endDate().plusDays(1));

        SubscriptionDto active = subscriptionService.getActive(s);
        assertThat(active.planCode()).isEqualTo(PlanCode.START);
        assertThat(active.startDate()).isEqualTo(pro.endDate().plusDays(1));
        assertThat(fx.balance(s)).isEqualTo(Money.ZERO);
    }

    @Test
    void scheduledDowngradeWithoutFundsFallsBackToFree() {
        long s = fx.sellerWithPlan(PlanCode.PRO);
        subscriptionService.changePlan(s, PlanCode.START, BillingPeriod.MONTHLY);
        SubscriptionDto pro = subscriptionService.getActive(s);

        subscriptionService.expireDue(s, pro.endDate().plusDays(1));

        assertThat(subscriptionService.getActive(s).planCode()).isEqualTo(PlanCode.FREE);
    }

    @Test
    void expiryWarningOnlyForPaidPlanEndingWithinThreeDays() {
        long free = fx.sellerWithPlan(PlanCode.FREE);
        long paid = fx.sellerWithPlan(PlanCode.START);
        SubscriptionDto start = subscriptionService.getActive(paid);

        assertThat(subscriptionService.expiryWarning(free)).isEmpty();
        assertThat(subscriptionService.expiryWarning(paid, start.endDate().minusDays(4))).isEmpty();
        assertThat(subscriptionService.expiryWarning(paid, start.endDate().minusDays(3))).contains(start.endDate());
        assertThat(subscriptionService.expiryWarning(paid, start.endDate().minusDays(1))).contains(start.endDate());
    }
}
