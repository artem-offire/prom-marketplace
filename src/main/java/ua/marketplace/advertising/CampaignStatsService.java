package ua.marketplace.advertising;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.marketplace.advertising.dto.BidStatsDto;
import ua.marketplace.advertising.dto.CampaignStatsDto;
import ua.marketplace.catalog.ProductService;
import ua.marketplace.catalog.ProductView;
import ua.marketplace.common.error.ErrorCode;
import ua.marketplace.common.error.NotFoundException;
import ua.marketplace.common.money.Money;

@Service
public class CampaignStatsService {

    private static final Instant FAR_FUTURE = Instant.parse("9999-12-31T00:00:00Z");

    private final AdCampaignRepository campaignRepo;
    private final AdBidRepository bidRepo;
    private final AdImpressionRepository impressionRepo;
    private final AdClickRepository clickRepo;
    private final ProductService productService;
    private final Clock clock;

    public CampaignStatsService(AdCampaignRepository campaignRepo, AdBidRepository bidRepo,
                                AdImpressionRepository impressionRepo, AdClickRepository clickRepo,
                                ProductService productService, Clock clock) {
        this.campaignRepo = campaignRepo;
        this.bidRepo = bidRepo;
        this.impressionRepo = impressionRepo;
        this.clickRepo = clickRepo;
        this.productService = productService;
        this.clock = clock;
    }

    /** Покази, кліки (без повторних і прострочених), CTR і витрати за період (дати включно, київський час). */
    @Transactional(readOnly = true)
    public CampaignStatsDto stats(Long campaignId, LocalDate from, LocalDate to) {
        if (!campaignRepo.existsById(campaignId)) {
            throw new NotFoundException(ErrorCode.CAMPAIGN_NOT_FOUND, "Campaign not found: " + campaignId);
        }
        Instant start = from == null ? Instant.EPOCH : from.atStartOfDay(clock.getZone()).toInstant();
        Instant end = to == null ? FAR_FUTURE : to.plusDays(1).atStartOfDay(clock.getZone()).toInstant();

        long impressions = impressionRepo.countByCampaignInPeriod(campaignId, start, end);
        long clicks = 0;
        long paid = 0;
        Money spend = Money.ZERO;
        for (AdClick c : clickRepo.findByCampaignInPeriod(campaignId, start, end)) {
            if (ClickStatus.counted().contains(c.getStatus())) {
                clicks++;
            }
            if (c.getStatus() == ClickStatus.CHARGED) {
                paid++;
                spend = spend.plus(c.getChargedAmount());
            }
        }
        return new CampaignStatsDto(campaignId, from, to, impressions, clicks, paid,
            CampaignStatsCalculator.ctr(clicks, impressions), spend.amount());
    }

    /** Для кожної ставки: показник якості товару і середня фактична ціна оплаченого кліка. */
    @Transactional(readOnly = true)
    public List<BidStatsDto> bidStats(Long campaignId) {
        if (!campaignRepo.existsById(campaignId)) {
            throw new NotFoundException(ErrorCode.CAMPAIGN_NOT_FOUND, "Campaign not found: " + campaignId);
        }
        List<AdBid> bids = bidRepo.findByCampaignId(campaignId);
        Map<Long, ProductView> products = new HashMap<>();
        for (ProductView v : productService.findViews(bids.stream().map(AdBid::getProductId).toList())) {
            products.put(v.id(), v);
        }
        List<BidStatsDto> result = new ArrayList<>();
        for (AdBid b : bids) {
            List<AdClick> charged = clickRepo.findChargedByBid(b.getId());
            BigDecimal actual = null;
            if (!charged.isEmpty()) {
                Money sum = Money.ZERO;
                for (AdClick c : charged) {
                    sum = sum.plus(c.getChargedAmount());
                }
                actual = sum.amount().divide(BigDecimal.valueOf(charged.size()), 2, RoundingMode.HALF_UP);
            }
            ProductView pv = products.get(b.getProductId());
            BigDecimal qs = pv == null || pv.qualityScore() == null ? new BigDecimal("0.50") : pv.qualityScore();
            result.add(new BidStatsDto(b.getId(), b.getProductId(), b.getBidAmount().amount(), qs,
                charged.size(), actual));
        }
        result.sort(Comparator.comparing(BidStatsDto::bidId));
        return result;
    }
}
