package ua.marketplace.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ua.marketplace.billing.AccountCodes.REVENUE_COMMISSION;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import ua.marketplace.common.error.BusinessRuleException;
import ua.marketplace.common.error.ErrorCode;
import ua.marketplace.common.money.Money;
import ua.marketplace.order.dto.CheckoutItem;
import ua.marketplace.order.dto.CheckoutRequest;
import ua.marketplace.order.dto.OrderDto;
import ua.marketplace.payment.PaymentService;
import ua.marketplace.payment.PaymentStatus;
import ua.marketplace.payment.WebhookResult;
import ua.marketplace.payment.dto.PaymentDto;
import ua.marketplace.payment.dto.WebhookRequest;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
class OrderReturnTest {

    private final OrderService orderService;
    private final PaymentService paymentService;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final TestFixtures fx;

    OrderReturnTest(OrderService orderService, PaymentService paymentService, JdbcTemplate jdbc, Clock clock,
                    TestFixtures fx) {
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.jdbc = jdbc;
        this.clock = clock;
        this.fx = fx;
    }

    @Test
    void returnWithinFourteenDaysRefundsCommission() {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        OrderDto order = completedCashOrder(seller);
        completedDaysAgo(order.id(), 10);
        Money balanceBefore = fx.balance(seller);
        Money revenueBefore = fx.ledger(REVENUE_COMMISSION);

        OrderDto returned = orderService.apply(order.id(), OrderAction.RETURN);

        assertThat(returned.status()).isEqualTo(OrderStatus.RETURNED);
        Money commission = Money.of(order.commissionAmount().signum() > 0
            ? order.commissionAmount() : orderService.get(order.id()).commissionAmount());
        assertThat(fx.balance(seller)).isEqualTo(balanceBefore.plus(commission));
        assertThat(fx.ledger(REVENUE_COMMISSION)).isEqualTo(revenueBefore.minus(commission));
    }

    @Test
    void returnAfterFifteenDaysIsRejected() {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        OrderDto order = completedCashOrder(seller);
        completedDaysAgo(order.id(), 15);

        assertThatThrownBy(() -> orderService.apply(order.id(), OrderAction.RETURN))
            .isInstanceOfSatisfying(BusinessRuleException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.RETURN_PERIOD_EXPIRED));
        assertThat(orderService.get(order.id()).status()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(orderService.allowedActions(order.id())).doesNotContain(OrderAction.RETURN);
        assertThat(ErrorCode.RETURN_PERIOD_EXPIRED.status().value()).isEqualTo(409);
    }

    @Test
    void returnIsOfferedOnlyInsideWindow() {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        OrderDto order = completedCashOrder(seller);

        completedDaysAgo(order.id(), 14);
        assertThat(orderService.allowedActions(order.id())).contains(OrderAction.RETURN);
        completedDaysAgo(order.id(), 15);
        assertThat(orderService.allowedActions(order.id())).doesNotContain(OrderAction.RETURN);
    }

    @Test
    void cancellingPaidOnlineOrderRefundsPayment() {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        OrderDto order = onlineOrder(seller);
        PaymentDto payment = capture(order.id());
        orderService.apply(order.id(), OrderAction.CONFIRM);

        orderService.apply(order.id(), OrderAction.CANCEL);

        assertThat(paymentService.get(payment.id()).status()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void returningPaidOnlineOrderRefundsPayment() {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        OrderDto order = onlineOrder(seller);
        PaymentDto payment = capture(order.id());
        orderService.apply(order.id(), OrderAction.CONFIRM);
        orderService.apply(order.id(), OrderAction.SHIP);
        orderService.apply(order.id(), OrderAction.COMPLETE);
        completedDaysAgo(order.id(), 3);

        orderService.apply(order.id(), OrderAction.RETURN);

        assertThat(paymentService.get(payment.id()).status()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void cancellingUnpaidOnlineOrderLeavesPendingPayment() {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        OrderDto order = onlineOrder(seller);
        PaymentDto payment = paymentService.init(order.id());

        orderService.apply(order.id(), OrderAction.CANCEL);

        assertThat(paymentService.get(payment.id()).status()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void deadlineIsFourteenCalendarDaysAfterCompletion() {
        ZoneId kyiv = ZoneId.of("Europe/Kyiv");
        Instant completed = LocalDate.of(2026, 3, 1).atTime(23, 30).atZone(kyiv).toInstant();

        assertThat(OrderStateMachine.returnDeadline(completed, kyiv)).isEqualTo(LocalDate.of(2026, 3, 15));
        assertThat(OrderStateMachine.returnPeriodOpen(completed, LocalDate.of(2026, 3, 15), kyiv)).isTrue();
        assertThat(OrderStateMachine.returnPeriodOpen(completed, LocalDate.of(2026, 3, 16), kyiv)).isFalse();
        assertThat(OrderStateMachine.returnPeriodOpen(null, LocalDate.of(2026, 3, 1), kyiv)).isFalse();
    }

    private OrderDto completedCashOrder(long seller) {
        long product = fx.createProduct(seller, fx.categoryId("Електроніка"), "Повернення-" + UUID.randomUUID(),
            "1000.00");
        OrderDto order = fx.placeCashOrder(product, 1);
        orderService.apply(order.id(), OrderAction.CONFIRM);
        orderService.apply(order.id(), OrderAction.SHIP);
        return orderService.apply(order.id(), OrderAction.COMPLETE);
    }

    private OrderDto onlineOrder(long seller) {
        long product = fx.createProduct(seller, fx.categoryId("Електроніка"), "Онлайн-" + UUID.randomUUID(), "500.00");
        return orderService.checkout(new CheckoutRequest("Покупець", "+380501112233", null, PaymentMethod.ONLINE,
            List.of(new CheckoutItem(product, 1))));
    }

    private PaymentDto capture(long orderId) {
        PaymentDto payment = paymentService.init(orderId);
        return paymentService.handleWebhook(new WebhookRequest(payment.providerRef(), WebhookResult.SUCCESS));
    }

    private void completedDaysAgo(long orderId, int days) {
        Instant at = Instant.now(clock).minus(Duration.ofDays(days));
        jdbc.update("update orders set completed_at = ? where id = ?", Timestamp.from(at), orderId);
    }
}
