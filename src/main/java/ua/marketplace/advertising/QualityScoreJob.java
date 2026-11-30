package ua.marketplace.advertising;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Щоночі о 00:15 за київським часом перераховує показник якості всіх рекламованих товарів. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class QualityScoreJob {

    private static final Logger log = LoggerFactory.getLogger(QualityScoreJob.class);

    private final QualityScoreService qualityScoreService;

    public QualityScoreJob(QualityScoreService qualityScoreService) {
        this.qualityScoreService = qualityScoreService;
    }

    @Scheduled(cron = "0 15 0 * * *", zone = "Europe/Kyiv")
    public void run() {
        log.info("Quality score recalculated for {} products", qualityScoreService.recalculateAll());
    }
}
