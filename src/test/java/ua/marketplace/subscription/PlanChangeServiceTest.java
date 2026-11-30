package ua.marketplace.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import ua.marketplace.common.error.BusinessRuleException;
import ua.marketplace.common.error.ErrorCode;
import ua.marketplace.common.money.Money;
import ua.marketplace.subscription.dto.PlanChangeQuote;
import ua.marketplace.subscription.dto.SubscriptionDto;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
class PlanChangeServiceTest {

    private final SubscriptionService subscriptionService;
    private final TestFixtures fx;

    PlanChangeServiceTest(SubscriptionService subscriptionService, TestFixtures fx) {
        this.subscriptionService = subscriptionService;
        this.fx = fx;
    }

    @Test
    void upgradeChargesDifferenceAfterCreditAndStartsToday() {
        long s = fx.sellerWithPlan(PlanCode.PRO);
        SubscriptionDto pro = subscriptionService.getActive(s);
        LocalDate today = pro.endDate().minusDays(15);
        long total = ChronoUnit.DAYS.between(pro.startDate(), pro.endDate());
        Money credit = PlanChangeCalculator.credit(Money.of("2490.00"), 15, total);
        Money charge = Money.of("5990.00").minus(credit);
        fx.topUp(s, "5990.00");

        PlanChangeQuote quote = subscriptionService.changePlan(s, PlanCode.BUSINESS, BillingPeriod.MONTHLY, today);

        assertThat(quote.deferred()).isFalse();
        assertThat(Money.of(quote.credit())).isEqualTo(credit);
        assertThat(Money.of(quote.charge())).isEqualTo(charge);
        SubscriptionDto active = subscriptionService.getActive(s);
        assertThat(active.planCode()).isEqualTo(PlanCode.BUSINESS);
        assertThat(active.startDate()).isEqualTo(today);
        assertThat(active.endDate()).isEqualTo(today.plusMonths(1));
        assertThat(fx.balance(s)).isEqualTo(credit);
    }

    @Test
    void chargeIsZeroWhenCreditExceedsNewPrice() {
        long s = fx.registerSeller();
        fx.topUp(s, "24900.00");
        subscriptionService.purchase(s, PlanCode.PRO, BillingPeriod.YEARLY);
        SubscriptionDto pro = subscriptionService.getActive(s);

        PlanChangeQuote quote = subscriptionService.changePlan(s, PlanCode.BUSINESS, BillingPeriod.MONTHLY,
            pro.startDate().plusDays(1));

        assertThat(quote.charge()).isEqualByComparingTo("0.00");
        assertThat(subscriptionService.getActive(s).planCode()).isEqualTo(PlanCode.BUSINESS);
        assertThat(fx.balance(s)).isEqualTo(Money.ZERO);
    }

    @Test
    void downgradeIsDeferredWithoutCharge() {
        long s = fx.sellerWithPlan(PlanCode.PRO);
        fx.topUp(s, "100.00");

        PlanChangeQuote quote = subscriptionService.changePlan(s, PlanCode.START, BillingPeriod.MONTHLY);

        SubscriptionDto active = subscriptionService.getActive(s);
        assertThat(quote.deferred()).isTrue();
        assertThat(quote.effectiveDate()).isEqualTo(active.endDate());
        assertThat(active.planCode()).isEqualTo(PlanCode.PRO);
        assertThat(active.pendingPlanCode()).isEqualTo(PlanCode.START);
        assertThat(fx.balance(s)).isEqualTo(Money.of("100.00"));
    }

    @Test
    void upgradeWithoutFundsKeepsCurrentPlan() {
        long s = fx.sellerWithPlan(PlanCode.PRO);

        assertThatThrownBy(() -> subscriptionService.changePlan(s, PlanCode.BUSINESS, BillingPeriod.MONTHLY))
            .isInstanceOfSatisfying(BusinessRuleException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.INSUFFICIENT_FUNDS));

        assertThat(subscriptionService.getActive(s).planCode()).isEqualTo(PlanCode.PRO);
    }

    @Test
    void sameActivePlanIsRejected() {
        long s = fx.sellerWithPlan(PlanCode.START);

        assertThatThrownBy(() -> subscriptionService.changePlan(s, PlanCode.START, BillingPeriod.MONTHLY))
            .isInstanceOfSatisfying(BusinessRuleException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID_PLAN_CHANGE));
    }

    @Test
    void purchaseFromPaidPlanUsesRecalculation() {
        long s = fx.sellerWithPlan(PlanCode.START);
        fx.topUp(s, "2490.00");

        subscriptionService.purchase(s, PlanCode.PRO, BillingPeriod.MONTHLY);

        assertThat(subscriptionService.getActive(s).planCode()).isEqualTo(PlanCode.PRO);
        assertThat(fx.balance(s).isPositive()).isTrue();
    }
}
