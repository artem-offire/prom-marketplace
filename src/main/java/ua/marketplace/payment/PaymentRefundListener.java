package ua.marketplace.payment;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import ua.marketplace.order.OrderCancelledEvent;

/** Скасування або повернення онлайн-оплаченого замовлення автоматично повертає платіж (REFUNDED). */
@Component
public class PaymentRefundListener {

    private final PaymentRepository repo;
    private final PaymentService paymentService;

    public PaymentRefundListener(PaymentRepository repo, PaymentService paymentService) {
        this.repo = repo;
        this.paymentService = paymentService;
    }

    @EventListener
    public void on(OrderCancelledEvent e) {
        repo.findByOrderId(e.orderId())
            .filter(p -> p.getStatus() == PaymentStatus.CAPTURED)
            .ifPresent(p -> paymentService.refund(p.getId()));
    }
}
