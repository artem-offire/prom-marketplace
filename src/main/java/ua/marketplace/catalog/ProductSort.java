package ua.marketplace.catalog;

import java.util.Locale;
import org.springframework.data.domain.Sort;

/** Порядок результатів вітрини. Значення параметра: new, price_asc, price_desc. */
public enum ProductSort {
    NEWEST("new", Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"))),
    PRICE_ASC("price_asc", Sort.by(Sort.Direction.ASC, "price").and(Sort.by(Sort.Direction.DESC, "id"))),
    PRICE_DESC("price_desc", Sort.by(Sort.Direction.DESC, "price").and(Sort.by(Sort.Direction.DESC, "id")));

    private final String param;
    private final Sort sort;

    ProductSort(String param, Sort sort) {
        this.param = param;
        this.sort = sort;
    }

    public String param() {
        return param;
    }

    public Sort sort() {
        return sort;
    }

    /** Невідоме або порожнє значення дає NEWEST. */
    public static ProductSort fromParam(String value) {
        if (value == null) {
            return NEWEST;
        }
        String v = value.trim().toLowerCase(Locale.ROOT);
        for (ProductSort s : values()) {
            if (s.param.equals(v)) {
                return s;
            }
        }
        return NEWEST;
    }
}
