package ua.marketplace.web.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import ua.marketplace.order.OrderService;
import ua.marketplace.order.dto.OrderDto;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.Html;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
@AutoConfigureMockMvc
class CartPageTest {

    private final MockMvc mvc;
    private final TestFixtures fx;
    private final OrderService orderService;

    CartPageTest(MockMvc mvc, TestFixtures fx, OrderService orderService) {
        this.mvc = mvc;
        this.fx = fx;
        this.orderService = orderService;
    }

    @Test
    void twoProductsOfOneSellerBecomeOneOrderWithTwoItems() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        long first = fx.createProduct(seller, category, "Кошик-А-" + UUID.randomUUID(), "100.00");
        long second = fx.createProduct(seller, category, "Кошик-Б-" + UUID.randomUUID(), "50.00");
        MockHttpSession session = new MockHttpSession();

        mvc.perform(post("/cart/add").session(session).param("productId", String.valueOf(first)).param("quantity", "2"))
            .andExpect(redirectedUrl("/cart"));
        mvc.perform(post("/cart/add").session(session).param("productId", String.valueOf(second)))
            .andExpect(redirectedUrl("/cart"));

        String cart = Html.body(mvc.perform(get("/cart").session(session)).andExpect(status().isOk()).andReturn());
        assertThat(cart).contains("data-test=\"cart-lines\"").contains(Html.uah("250,00"));
        Html.assertClean(cart);

        MvcResult result = mvc.perform(post("/cart/checkout").session(session)
                .param("buyerName", "Покупець").param("buyerPhone", "+380501112233")
                .param("paymentMethod", "CASH_ON_DELIVERY"))
            .andExpect(status().is3xxRedirection()).andReturn();
        long orderId = Html.lastId(result.getResponse().getRedirectedUrl());

        OrderDto order = orderService.get(orderId);
        assertThat(order.items()).hasSize(2);
        assertThat(order.total()).isEqualByComparingTo("250.00");
        assertThat(session.getAttribute(Cart.SESSION_KEY)).isNull();
    }

    @Test
    void productOfAnotherSellerIsRejectedWithExplanation() throws Exception {
        long category = fx.freshCategory();
        long a = fx.createProduct(fx.sellerWithPlan(PlanCode.START), category, "Продавець-А-" + UUID.randomUUID(), "10.00");
        long b = fx.createProduct(fx.sellerWithPlan(PlanCode.START), category, "Продавець-Б-" + UUID.randomUUID(), "10.00");
        MockHttpSession session = new MockHttpSession();

        mvc.perform(post("/cart/add").session(session).param("productId", String.valueOf(a)));
        mvc.perform(post("/cart/add").session(session).param("productId", String.valueOf(b)))
            .andExpect(flash().attribute("flashError", CartController.ONE_SELLER_MESSAGE));

        Cart cart = (Cart) session.getAttribute(Cart.SESSION_KEY);
        assertThat(cart.getItems()).containsOnlyKeys(a);
    }

    @Test
    void newSessionHasEmptyCartWithoutError() throws Exception {
        String html = Html.body(mvc.perform(get("/cart").session(new MockHttpSession()))
            .andExpect(status().isOk()).andReturn());

        assertThat(html).contains("data-test=\"cart-empty\"").contains("Кошик порожній");
        Html.assertClean(html);
    }

    @Test
    void checkoutOfEmptyCartRedirectsBack() throws Exception {
        mvc.perform(post("/cart/checkout").session(new MockHttpSession())
                .param("buyerName", "Покупець").param("buyerPhone", "+380501112233")
                .param("paymentMethod", "CASH_ON_DELIVERY"))
            .andExpect(redirectedUrl("/cart"))
            .andExpect(flash().attribute("flashError", "Кошик порожній"));
    }

    @Test
    void productPageOffersAddToCart() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long product = fx.createProduct(seller, fx.freshCategory(), "Кнопка-" + UUID.randomUUID(), "10.00");

        String html = Html.body(mvc.perform(get("/products/" + product)).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("data-test=\"add-to-cart\"").contains("formaction=\"/cart/add\"");
    }
}
