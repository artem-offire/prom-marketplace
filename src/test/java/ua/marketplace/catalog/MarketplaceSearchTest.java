package ua.marketplace.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import ua.marketplace.catalog.dto.ProductDto;
import ua.marketplace.common.web.PageResponse;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.IntegrationTest;
import ua.marketplace.support.TestFixtures;

@IntegrationTest
class MarketplaceSearchTest {

    private final MarketplaceQueryService queryService;
    private final TestFixtures fx;

    MarketplaceSearchTest(MarketplaceQueryService queryService, TestFixtures fx) {
        this.queryService = queryService;
        this.fx = fx;
    }

    @Test
    void textSearchIsCaseInsensitive() {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        String token = token();
        fx.createProduct(seller, category, "Навушники A " + token, "100.00");
        fx.createProduct(seller, category, "Чохол B " + token, "50.00");

        PageResponse<ProductDto> page = queryService.search(category, "НаВуШ", 0, 20);

        assertThat(page.content()).extracting(ProductDto::title).containsExactly("Навушники A " + token);
    }

    @Test
    void categoryFilterReturnsOnlyThatCategory() {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long first = fx.freshCategory();
        long second = fx.freshCategory();
        String token = token();
        fx.createProduct(seller, first, "Перший " + token, "10.00");
        fx.createProduct(seller, second, "Другий " + token, "10.00");

        PageResponse<ProductDto> page = queryService.search(first, token, 0, 20);

        assertThat(page.content()).extracting(ProductDto::categoryId).containsOnly(first);
        assertThat(page.totalElements()).isEqualTo(1);
    }

    @Test
    void secondPageHasCorrectTotal() {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        for (int i = 0; i < 25; i++) {
            fx.createProduct(seller, category, "Товар " + i, "10.00");
        }

        PageResponse<ProductDto> page = queryService.search(category, null, 1, 10);

        assertThat(page.page()).isEqualTo(1);
        assertThat(page.content()).hasSize(10);
        assertThat(page.totalElements()).isEqualTo(25);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    void percentAndUnderscoreAreSearchedLiterally() {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        fx.createProduct(seller, category, "Знижка 50% на все", "10.00");
        fx.createProduct(seller, category, "Знижка 500 гривень", "10.00");
        fx.createProduct(seller, category, "код a_b", "10.00");
        fx.createProduct(seller, category, "код axb", "10.00");

        assertThat(queryService.search(category, "50%", 0, 20).content())
            .extracting(ProductDto::title).containsExactly("Знижка 50% на все");
        assertThat(queryService.search(category, "a_b", 0, 20).content())
            .extracting(ProductDto::title).containsExactly("код a_b");
    }

    @Test
    void sortByPrice() {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        fx.createProduct(seller, category, "Середній", "20.00");
        fx.createProduct(seller, category, "Дорогий", "30.00");
        fx.createProduct(seller, category, "Дешевий", "10.00");

        assertThat(queryService.search(category, null, ProductSort.PRICE_ASC, 0, 20).content())
            .extracting(ProductDto::title).containsExactly("Дешевий", "Середній", "Дорогий");
        assertThat(queryService.search(category, null, ProductSort.PRICE_DESC, 0, 20).content())
            .extracting(ProductDto::title).containsExactly("Дорогий", "Середній", "Дешевий");
        assertThat(queryService.search(category, null, ProductSort.NEWEST, 0, 20).content())
            .extracting(ProductDto::title).containsExactly("Дешевий", "Дорогий", "Середній");
    }

    @Test
    void sortParamParsing() {
        assertThat(ProductSort.fromParam("price_asc")).isEqualTo(ProductSort.PRICE_ASC);
        assertThat(ProductSort.fromParam("PRICE_DESC")).isEqualTo(ProductSort.PRICE_DESC);
        assertThat(ProductSort.fromParam("bogus")).isEqualTo(ProductSort.NEWEST);
        assertThat(ProductSort.fromParam(null)).isEqualTo(ProductSort.NEWEST);
        assertThat(MarketplaceQueryService.escapeLike("50%_\\")).isEqualTo("50\\%\\_\\\\");
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }
}
