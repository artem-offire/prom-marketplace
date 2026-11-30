package ua.marketplace.advertising;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdClickRepository extends JpaRepository<AdClick, Long> {

    boolean existsByImpressionId(UUID impressionId);

    @Query("select count(c) from AdClick c, AdImpression i where c.impressionId = i.id "
            + "and i.productId = :productId and c.status in :statuses")
    long countCountedClicksByProduct(@Param("productId") Long productId,
                                     @Param("statuses") Collection<ClickStatus> statuses);

    @Query("select c from AdClick c, AdImpression i where c.impressionId = i.id "
            + "and i.campaignId = :campaignId and c.clickedAt >= :from and c.clickedAt < :to")
    List<AdClick> findByCampaignInPeriod(@Param("campaignId") Long campaignId, @Param("from") Instant from,
                                         @Param("to") Instant to);

    @Query("select c from AdClick c, AdImpression i where c.impressionId = i.id "
            + "and i.bidId = :bidId and c.status = ua.marketplace.advertising.ClickStatus.CHARGED")
    List<AdClick> findChargedByBid(@Param("bidId") Long bidId);
}
