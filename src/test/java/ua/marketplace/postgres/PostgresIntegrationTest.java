package ua.marketplace.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.marketplace.billing.AccountCodes.REVENUE_ADS;
import static ua.marketplace.billing.AccountCodes.sellerBalance;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ua.marketplace.billing.LedgerService;
import ua.marketplace.billing.Posting;
import ua.marketplace.billing.PostingLine;
import ua.marketplace.billing.TransactionType;
import ua.marketplace.catalog.MarketplaceQueryService;
import ua.marketplace.catalog.dto.ProductDto;
import ua.marketplace.common.error.BusinessRuleException;
import ua.marketplace.common.money.Money;
import ua.marketplace.common.web.PageResponse;
import ua.marketplace.subscription.PlanCode;
import ua.marketplace.support.TestFixtures;

/** Міграції та ключові сценарії на PostgreSQL 16. Пропускається, якщо Docker недоступний. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "app.scheduling.enabled=false")
@ActiveProfiles("postgres")
class PostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final MarketplaceQueryService queryService;
    private final TestFixtures fx;

    PostgresIntegrationTest(JdbcTemplate jdbc, LedgerService ledger, MarketplaceQueryService queryService,
                            TestFixtures fx) {
        this.jdbc = jdbc;
        this.ledger = ledger;
        this.queryService = queryService;
        this.fx = fx;
    }

    @Test
    void allVersionedMigrationsAreApplied() {
        Integer failed = jdbc.queryForObject(
            "select count(*) from flyway_schema_history where success = false", Integer.class);
        List<String> versions = jdbc.queryForList(
            "select version from flyway_schema_history where version is not null order by installed_rank",
            String.class);

        assertThat(failed).isZero();
        assertThat(versions).startsWith("1", "2", "3", "4", "5", "6", "7");
    }

    @Test
    void concurrentChargesProduceExactlyFiveSuccesses() throws Exception {
        long s = fx.registerSeller();
        fx.topUp(s, "500.00");
        ExecutorService pool = Executors.newFixedThreadPool(10);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String key = "PG-CONC-" + UUID.randomUUID();
            Callable<Boolean> task = () -> {
                start.await();
                try {
                    ledger.post(new Posting(TransactionType.AD_CLICK_CHARGE, key, "TEST", "1", "test", false,
                        List.of(PostingLine.debit(sellerBalance(s), Money.of("100.00")),
                            PostingLine.credit(REVENUE_ADS, Money.of("100.00")))));
                    return true;
                } catch (BusinessRuleException e) {
                    return false;
                }
            };
            futures.add(pool.submit(task));
        }
        start.countDown();
        int ok = 0;
        for (Future<Boolean> f : futures) {
            if (f.get(60, TimeUnit.SECONDS)) {
                ok++;
            }
        }
        pool.shutdown();

        assertThat(ok).isEqualTo(5);
        assertThat(fx.balance(s)).isEqualTo(Money.ZERO);
    }

    @Test
    void searchIsCaseInsensitiveAndPagedOnPostgres() {
        long seller = fx.sellerWithPlan(PlanCode.START);
        long category = fx.freshCategory();
        for (int i = 0; i < 12; i++) {
            fx.createProduct(seller, category, "Навушники " + i, "10.00");
        }
        fx.createProduct(seller, category, "Знижка 50% сьогодні", "10.00");
        fx.createProduct(seller, category, "Знижка 500 гривень", "10.00");

        PageResponse<ProductDto> page = queryService.search(category, "НАВУШ", 1, 5);

        assertThat(page.totalElements()).isEqualTo(12);
        assertThat(page.content()).hasSize(5);
        assertThat(queryService.search(category, "50%", 0, 20).content())
            .extracting(ProductDto::title).containsExactly("Знижка 50% сьогодні");
    }
}
