package ua.marketplace.web.shop;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import ua.marketplace.catalog.MarketplaceQueryService;
import ua.marketplace.catalog.dto.ProductDto;
import ua.marketplace.common.error.BusinessRuleException;
import ua.marketplace.common.error.ErrorCode;
import ua.marketplace.common.error.NotFoundException;
import ua.marketplace.order.OrderService;
import ua.marketplace.order.PaymentMethod;
import ua.marketplace.order.dto.CheckoutItem;
import ua.marketplace.order.dto.OrderDto;
import ua.marketplace.payment.PaymentService;
import ua.marketplace.subscription.PlanFeature;
import ua.marketplace.subscription.PlanLimits;
import ua.marketplace.web.support.Flash;
import ua.marketplace.web.support.UiErrors;

/** Кошик у сесії: кілька товарів одного продавця оформлюються одним замовленням. */
@Controller
public class CartController {

    static final String ONE_SELLER_MESSAGE =
        "Кошик стосується одного продавця: оформіть або очистіть поточний кошик, щоб додати товар іншого продавця";

    private final MarketplaceQueryService queryService;
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final PlanLimits planLimits;
    private final UiErrors uiErrors;

    public CartController(MarketplaceQueryService queryService, OrderService orderService,
                          PaymentService paymentService, PlanLimits planLimits, UiErrors uiErrors) {
        this.queryService = queryService;
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.planLimits = planLimits;
        this.uiErrors = uiErrors;
    }

    /** Рядок кошика для сторінки. */
    public record CartLine(ProductDto product, int quantity, BigDecimal lineTotal) {
    }

    @PostMapping("/cart/add")
    public String add(@RequestParam Long productId, @RequestParam(defaultValue = "1") int quantity,
                      HttpSession session, RedirectAttributes redirect) {
        ProductDto product = queryService.findVisible(productId)
            .orElseThrow(() -> new NotFoundException(ErrorCode.PRODUCT_NOT_FOUND, "Product not found: " + productId));
        Cart cart = cart(session);
        if (cart.add(product.id(), product.sellerId(), Math.min(Math.max(1, quantity), Cart.MAX_QUANTITY))) {
            session.setAttribute(Cart.SESSION_KEY, cart);
            redirect.addFlashAttribute(Flash.SUCCESS, "Товар «" + product.title() + "» додано в кошик");
        } else {
            redirect.addFlashAttribute(Flash.ERROR, ONE_SELLER_MESSAGE);
        }
        return "redirect:/cart";
    }

    @PostMapping("/cart/remove")
    public String remove(@RequestParam Long productId, HttpSession session) {
        Cart cart = cart(session);
        cart.remove(productId);
        session.setAttribute(Cart.SESSION_KEY, cart);
        return "redirect:/cart";
    }

    @PostMapping("/cart/clear")
    public String clear(HttpSession session) {
        session.removeAttribute(Cart.SESSION_KEY);
        return "redirect:/cart";
    }

    @GetMapping("/cart")
    public String view(HttpSession session, Model model) {
        populate(session, model);
        model.addAttribute("form", new CartCheckoutForm());
        return "shop/cart";
    }

    @PostMapping("/cart/checkout")
    public String checkout(@Valid @ModelAttribute("form") CartCheckoutForm form, BindingResult br,
                           HttpSession session, Model model, RedirectAttributes redirect) {
        Cart cart = cart(session);
        if (cart.isEmpty()) {
            redirect.addFlashAttribute(Flash.ERROR, "Кошик порожній");
            return "redirect:/cart";
        }
        if (form.getPaymentMethod() == PaymentMethod.ONLINE && !onlineAllowed(cart)) {
            br.rejectValue("paymentMethod", "online.not.allowed", "Онлайн-оплата недоступна для цього продавця");
        }
        if (!br.hasErrors()) {
            List<CheckoutItem> items = new ArrayList<>();
            for (Map.Entry<Long, Integer> e : cart.orderedItems().entrySet()) {
                items.add(new CheckoutItem(e.getKey(), e.getValue()));
            }
            try {
                OrderDto order = orderService.checkout(form.toRequest(items));
                session.removeAttribute(Cart.SESSION_KEY);
                redirect.addFlashAttribute(Flash.SUCCESS, "Замовлення №" + order.id() + " оформлено");
                if (order.paymentMethod() == PaymentMethod.ONLINE) {
                    try {
                        paymentService.init(order.id());
                    } catch (BusinessRuleException e) {
                        redirect.addFlashAttribute(Flash.ERROR, uiErrors.message(e.code()));
                    }
                }
                return "redirect:/orders/" + order.id();
            } catch (BusinessRuleException e) {
                br.reject(e.code().name(), uiErrors.message(e.code()));
            } catch (NotFoundException e) {
                br.reject(e.code().name(), "Деякі товари з кошика більше недоступні");
            }
        }
        populate(session, model);
        return "shop/cart";
    }

    private void populate(HttpSession session, Model model) {
        Cart cart = cart(session);
        List<CartLine> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Map.Entry<Long, Integer> e : cart.orderedItems().entrySet()) {
            Optional<ProductDto> product = queryService.findVisible(e.getKey());
            if (product.isEmpty()) {
                cart.remove(e.getKey());
                continue;
            }
            BigDecimal lineTotal = product.get().price().multiply(BigDecimal.valueOf(e.getValue()));
            lines.add(new CartLine(product.get(), e.getValue(), lineTotal));
            total = total.add(lineTotal);
        }
        boolean online = !cart.isEmpty() && onlineAllowed(cart);
        model.addAttribute("lines", lines);
        model.addAttribute("total", total);
        model.addAttribute("onlineAllowed", online);
        model.addAttribute("paymentMethods", online
            ? List.of(PaymentMethod.CASH_ON_DELIVERY, PaymentMethod.ONLINE)
            : List.of(PaymentMethod.CASH_ON_DELIVERY));
    }

    private boolean onlineAllowed(Cart cart) {
        return cart.getSellerId() != null && planLimits.hasFeature(cart.getSellerId(), PlanFeature.ONLINE_PAYMENTS);
    }

    /** Нова або прострочена сесія дає порожній кошик без помилки. */
    private static Cart cart(HttpSession session) {
        Object value = session.getAttribute(Cart.SESSION_KEY);
        return value instanceof Cart c ? c : new Cart();
    }
}
