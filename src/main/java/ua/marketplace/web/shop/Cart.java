package ua.marketplace.web.shop;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;

/** Кошик покупця в сесії: товари лише одного продавця, кількість за ідентифікатором товару. */
public class Cart implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String SESSION_KEY = "cart";
    public static final int MAX_QUANTITY = 999;

    private Long sellerId;
    private final Map<Long, Integer> items = new LinkedHashMap<>();

    /** false, якщо товар належить іншому продавцю, ніж уже додані. */
    public boolean add(Long productId, Long productSellerId, int quantity) {
        if (sellerId != null && !sellerId.equals(productSellerId) && !items.isEmpty()) {
            return false;
        }
        sellerId = productSellerId;
        items.merge(productId, Math.max(1, quantity), (a, b) -> Math.min(MAX_QUANTITY, a + b));
        return true;
    }

    public void remove(Long productId) {
        items.remove(productId);
        if (items.isEmpty()) {
            sellerId = null;
        }
    }

    public void clear() {
        items.clear();
        sellerId = null;
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    public int count() {
        return items.values().stream().mapToInt(Integer::intValue).sum();
    }

    public Long getSellerId() {
        return sellerId;
    }

    public Map<Long, Integer> getItems() {
        return Map.copyOf(items);
    }

    /** Порядок додавання зберігається. */
    public Map<Long, Integer> orderedItems() {
        return new LinkedHashMap<>(items);
    }
}
