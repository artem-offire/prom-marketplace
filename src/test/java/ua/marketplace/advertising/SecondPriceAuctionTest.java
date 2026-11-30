package ua.marketplace.advertising;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ua.marketplace.advertising.AuctionRanker.Candidate;
import ua.marketplace.advertising.AuctionRanker.Priced;
import ua.marketplace.common.money.Money;

class SecondPriceAuctionTest {

    private static final Instant T = Instant.parse("2026-01-01T10:00:00Z");
    private static final Money MIN_BID = Money.of("1.00");

    private static Candidate c(long id, String bid, String qs) {
        return new Candidate(id, 1L, id, 1L, Money.of(bid), new BigDecimal(qs), T);
    }

    @Test
    void exampleFromStory() {
        Candidate a = c(1, "2.00", "0.50");
        Candidate b = c(2, "1.50", "0.90");
        Candidate cc = c(3, "3.00", "0.30");

        List<Priced> priced = AuctionRanker.rankAndPrice(List.of(a, b, cc), 3, MIN_BID);

        assertThat(priced).extracting(p -> p.ranked().candidate().bidId()).containsExactly(2L, 1L, 3L);
        assertThat(priced).extracting(Priced::cpc)
            .containsExactly(Money.of("1.12"), Money.of("1.81"), Money.of("1.00"));
    }

    @ParameterizedTest
    @CsvSource({
        // bid1, qs1, bid2, qs2, expected cpc of the winner
        "1.50, 0.90, 2.00, 0.50, 1.12",
        "2.00, 0.50, 3.00, 0.30, 1.81",
        "1.10, 0.50, 1.00, 0.50, 1.01",
        "1.20, 0.50, 1.19, 0.50, 1.20",
        "5.00, 1.00, 0.50, 1.00, 1.00"
    })
    void winnerPaysMinimumToKeepPositionButNeverAboveBid(String bid1, String qs1, String bid2, String qs2,
                                                         String expected) {
        List<Priced> priced = AuctionRanker.rankAndPrice(List.of(c(1, bid1, qs1), c(2, bid2, qs2)), 2, MIN_BID);

        assertThat(priced.get(0).ranked().candidate().bidId()).isEqualTo(1L);
        assertThat(priced.get(0).cpc()).isEqualTo(Money.of(expected));
        assertThat(priced.get(0).cpc().compareTo(Money.of(bid1))).isLessThanOrEqualTo(0);
    }

    @Test
    void singleAdPaysCategoryMinimum() {
        List<Priced> priced = AuctionRanker.rankAndPrice(List.of(c(1, "3.00", "0.80")), 3, MIN_BID);

        assertThat(priced).singleElement().extracting(Priced::cpc).isEqualTo(MIN_BID);
    }

    @Test
    void lastShownSlotIsPricedAgainstNextCandidateNotShown() {
        List<Priced> priced = AuctionRanker.rankAndPrice(
            List.of(c(1, "2.00", "0.50"), c(2, "1.50", "0.90"), c(3, "3.00", "0.30")), 1, MIN_BID);

        assertThat(priced).singleElement().extracting(Priced::cpc).isEqualTo(Money.of("1.12"));
    }
}
