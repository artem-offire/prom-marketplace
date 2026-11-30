package ua.marketplace.advertising;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdImpressionRepository extends JpaRepository<AdImpression, UUID> {

    long countByProductId(Long productId);

    @Query("select distinct i.productId from AdImpression i")
    List<Long> findDistinctProductIds();

    @Query("select count(i) from AdImpression i where i.campaignId = :campaignId "
            + "and i.shownAt >= :from and i.shownAt < :to")
    long countByCampaignInPeriod(@Param("campaignId") Long campaignId, @Param("from") Instant from,
                                 @Param("to") Instant to);
}
