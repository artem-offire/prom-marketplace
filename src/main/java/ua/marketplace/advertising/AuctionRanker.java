package ua.marketplace.advertising;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import ua.marketplace.common.money.Money;

/** Чистий розрахунок аукціону без залежностей від Spring. */
public final class AuctionRanker {

    public record Candidate(long bidId, long campaignId, long productId, long categoryId,
                            Money bidAmount, BigDecimal qualityScore, Instant bidCreatedAt) {
    }

    public record Ranked(Candidate candidate, BigDecimal adRank, int position) {
    }

    /** Місце в аукціоні з ціною кліка за правилом другої ціни. */
    public record Priced(Ranked ranked, Money cpc) {
    }

    private static final BigDecimal STEP = new BigDecimal("0.01");

    private AuctionRanker() {
    }

    public static BigDecimal adRank(Money bid, BigDecimal qualityScore) {
        return bid.amount().multiply(qualityScore).setScale(4, RoundingMode.HALF_UP);
    }

    public static List<Ranked> rank(List<Candidate> candidates, int slots) {
        if (slots <= 0 || candidates.isEmpty()) {
            return List.of();
        }
        List<Candidate> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator
            .comparing((Candidate c) -> adRank(c.bidAmount(), c.qualityScore()), Comparator.reverseOrder())
            .thenComparing(Candidate::bidCreatedAt)
            .thenComparingLong(Candidate::bidId));

        Set<Long> seenProducts = new HashSet<>();
        List<Ranked> result = new ArrayList<>();
        for (Candidate c : sorted) {
            if (result.size() >= slots) {
                break;
            }
            if (seenProducts.add(c.productId())) {
                result.add(new Ranked(c, adRank(c.bidAmount(), c.qualityScore()), result.size() + 1));
            }
        }
        return result;
    }

    /**
     * Аукціон другої ціни: cpc_i = min(bid_i, max(minBid, round(adRank_{i+1} / qs_i + 0.01))),
     * останній учасник платить minBid (але не більше своєї ставки). Округлення HALF_UP.
     * Ціна рахується за повним рейтингом, а повертаються лише перші slots місць.
     */
    public static List<Priced> rankAndPrice(List<Candidate> candidates, int slots, Money minBid) {
        List<Ranked> all = rank(candidates, Integer.MAX_VALUE);
        List<Priced> result = new ArrayList<>();
        for (int i = 0; i < all.size() && i < slots; i++) {
            Ranked current = all.get(i);
            Ranked next = i + 1 < all.size() ? all.get(i + 1) : null;
            result.add(new Priced(current, cpc(current, next, minBid)));
        }
        return result;
    }

    public static Money cpc(Ranked current, Ranked next, Money minBid) {
        Money bid = current.candidate().bidAmount();
        if (next == null) {
            return Money.min(bid, minBid);
        }
        BigDecimal qs = current.candidate().qualityScore();
        if (qs == null || qs.signum() <= 0) {
            return bid;
        }
        BigDecimal price = next.adRank().divide(qs, 10, RoundingMode.HALF_UP).add(STEP)
            .setScale(2, RoundingMode.HALF_UP);
        return Money.min(bid, Money.max(minBid, Money.of(price)));
    }
}
