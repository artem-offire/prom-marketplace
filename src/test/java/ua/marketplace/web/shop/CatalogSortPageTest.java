package ua.marketplace.web.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.Html;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
@AutoConfigureMockMvc
class CatalogSortPageTest {

    private final MockMvc mvc;
    private final TestFixtures fx;

    CatalogSortPageTest(MockMvc mvc, TestFixtures fx) {
        this.mvc = mvc;
        this.fx = fx;
    }

    @Test
    void priceSortOrdersCards() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        fx.createProduct(seller, category, "Сорт-Дорогий", "300.00");
        fx.createProduct(seller, category, "Сорт-Дешевий", "100.00");
        fx.createProduct(seller, category, "Сорт-Середній", "200.00");

        String html = Html.body(mvc.perform(get("/catalog").param("category", String.valueOf(category))
            .param("sort", "price_asc")).andExpect(status().isOk()).andReturn());

        int cheap = html.indexOf("Сорт-Дешевий");
        int mid = html.indexOf("Сорт-Середній");
        int dear = html.indexOf("Сорт-Дорогий");
        assertThat(cheap).isPositive().isLessThan(mid);
        assertThat(mid).isLessThan(dear);
        assertThat(html).contains("<option value=\"price_asc\" selected=\"selected\">");
        Html.assertClean(html);
    }

    @Test
    void pagerKeepsFiltersAndSort() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        for (int i = 0; i < 25; i++) {
            fx.createProduct(seller, category, "Пейджер " + i, "10.00");
        }

        String html = Html.body(mvc.perform(get("/catalog").param("category", String.valueOf(category))
            .param("q", "пейджер").param("sort", "price_desc")).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("/catalog?category=" + category + "&amp;q=%D0%BF%D0%B5%D0%B9%D0%B4%D0%B6%D0%B5%D1%80"
            + "&amp;sort=price_desc&amp;page=1");
    }

    @Test
    void percentQueryIsLiteral() throws Exception {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        fx.createProduct(seller, category, "Акція 50% знижки", "10.00");
        fx.createProduct(seller, category, "Акція 500 бонусів", "10.00");

        String html = Html.body(mvc.perform(get("/catalog").param("category", String.valueOf(category))
            .param("q", "50%")).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("Акція 50% знижки").doesNotContain("Акція 500 бонусів");
    }
}
