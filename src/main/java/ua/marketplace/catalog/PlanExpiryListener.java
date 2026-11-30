package ua.marketplace.catalog;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import ua.marketplace.subscription.SubscriptionExpiredEvent;

/** Після переходу на дешевший пакет ховає найновіші товари понад ліміт. */
@Component
public class PlanExpiryListener {

    private final ProductService productService;

    public PlanExpiryListener(ProductService productService) {
        this.productService = productService;
    }

    @EventListener
    public void on(SubscriptionExpiredEvent e) {
        productService.hideOverLimit(e.sellerId(), e.productLimit());
    }
}
