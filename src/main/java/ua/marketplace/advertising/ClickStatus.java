package ua.marketplace.advertising;

import java.util.EnumSet;
import java.util.Set;

public enum ClickStatus {
    CHARGED, UNCHARGED_NO_FUNDS, UNCHARGED_BUDGET, DUPLICATE, EXPIRED;

    /** Кліки, що враховуються у статистиці та показнику якості (без повторних і прострочених). */
    public static Set<ClickStatus> counted() {
        return EnumSet.of(CHARGED, UNCHARGED_NO_FUNDS, UNCHARGED_BUDGET);
    }
}
