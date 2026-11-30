package ua.marketplace.subscription;

/** Підписка завершилась; productLimit це ліміт нового активного пакета. */
public record SubscriptionExpiredEvent(Long sellerId, PlanCode newPlan, int productLimit) {
}
