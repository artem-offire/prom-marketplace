package ua.marketplace.web.seller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import ua.marketplace.order.OrderAction;
import ua.marketplace.order.OrderService;
import ua.marketplace.order.OrderStatus;
import ua.marketplace.order.dto.OrderDto;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.Html;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
@AutoConfigureMockMvc
class SellerOrderReturnPageTest {

    private final MockMvc mvc;
    private final TestFixtures fx;
    private final OrderService orderService;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    SellerOrderReturnPageTest(MockMvc mvc, TestFixtures fx, OrderService orderService, JdbcTemplate jdbc,
                              Clock clock) {
        this.mvc = mvc;
        this.fx = fx;
        this.orderService = orderService;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Test
    void returnButtonWithinFourteenDaysAndRefundOnBalancePage() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        OrderDto order = completedOrder(seller, 10);
        String base = "/cabinet/" + seller + "/orders/" + order.id();

        String detail = Html.body(mvc.perform(get(base)).andExpect(status().isOk()).andReturn());
        assertThat(detail).contains(">Повернути</button>").contains("Повернення можливе до")
            .doesNotContain("data-test=\"return-expired\"");
        Html.assertClean(detail);

        mvc.perform(post(base + "/return")).andExpect(flash().attributeExists("flashSuccess"));
        assertThat(orderService.get(order.id()).status()).isEqualTo(OrderStatus.RETURNED);

        String balance = Html.body(mvc.perform(get("/cabinet/" + seller + "/balance"))
            .andExpect(status().isOk()).andReturn());
        assertThat(balance).contains("Повернення комісії");
    }

    @Test
    void noReturnButtonAfterFifteenDays() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.PRO);
        OrderDto order = completedOrder(seller, 15);
        String base = "/cabinet/" + seller + "/orders/" + order.id();

        String detail = Html.body(mvc.perform(get(base)).andExpect(status().isOk()).andReturn());

        assertThat(detail).doesNotContain(">Повернути</button>").contains("data-test=\"return-expired\"")
            .contains("Термін повернення минув");

        mvc.perform(post(base + "/return"))
            .andExpect(flash().attribute("flashError", "Термін повернення (14 днів від завершення) минув"));
        assertThat(orderService.get(order.id()).status()).isEqualTo(OrderStatus.COMPLETED);
    }

    private OrderDto completedOrder(long seller, int daysAgo) {
        long product = fx.createProduct(seller, fx.categoryId("Електроніка"), "Повернення-" + UUID.randomUUID(),
            "500.00");
        OrderDto order = fx.placeCashOrder(product, 1);
        orderService.apply(order.id(), OrderAction.CONFIRM);
        orderService.apply(order.id(), OrderAction.SHIP);
        orderService.apply(order.id(), OrderAction.COMPLETE);
        jdbc.update("update orders set completed_at = ? where id = ?",
            Timestamp.from(Instant.now(clock).minus(Duration.ofDays(daysAgo))), order.id());
        return order;
    }
}
