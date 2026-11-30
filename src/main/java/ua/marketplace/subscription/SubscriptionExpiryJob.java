package ua.marketplace.subscription;

import java.time.Clock;
import java.time.LocalDate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Щодня о 00:05 за київським часом переводить прострочені підписки на FREE. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SubscriptionExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionExpiryJob.class);

    private final SubscriptionService subscriptionService;
    private final Clock clock;

    public SubscriptionExpiryJob(SubscriptionService subscriptionService, Clock clock) {
        this.subscriptionService = subscriptionService;
        this.clock = clock;
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "Europe/Kyiv")
    public void run() {
        int expired = subscriptionService.expireDue(LocalDate.now(clock));
        log.info("Expired subscriptions: {}", expired);
    }
}
