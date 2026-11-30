package ua.marketplace.advertising;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.marketplace.catalog.ProductService;

/** Перерахунок показника якості товару за CTR; значення пишеться через публічний сервіс catalog. */
@Service
public class QualityScoreService {

    private final AdImpressionRepository impressionRepo;
    private final AdClickRepository clickRepo;
    private final ProductService productService;

    public QualityScoreService(AdImpressionRepository impressionRepo, AdClickRepository clickRepo,
                               ProductService productService) {
        this.impressionRepo = impressionRepo;
        this.clickRepo = clickRepo;
        this.productService = productService;
    }

    @Transactional
    public BigDecimal recalculate(Long productId) {
        long impressions = impressionRepo.countByProductId(productId);
        long clicks = clickRepo.countCountedClicksByProduct(productId, ClickStatus.counted());
        BigDecimal score = QualityScoreCalculator.score(clicks, impressions);
        productService.updateQualityScore(productId, score);
        return score;
    }

    /** Нічний перерахунок для всіх товарів, що мали покази. */
    @Transactional
    public int recalculateAll() {
        List<Long> ids = impressionRepo.findDistinctProductIds();
        for (Long id : ids) {
            recalculate(id);
        }
        return ids.size();
    }
}
