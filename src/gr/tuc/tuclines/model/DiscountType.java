package gr.tuc.tuclines.model;

import java.math.BigDecimal;

/** Κατηγορικές εκπτώσεις επιβάτη (BR-06). */
public enum DiscountType {
    NONE("NONE", "Καμία", 0, false),
    INFANT_FREE("INFANT", "Βρέφος 0–4", 100, false),
    CHILD_50("CHILD", "Παιδί 5–11", 50, false),
    LARGE_FAMILY_50("LARGE_FAMILY", "Πολύτεκνος", 50, true),
    DISABLED_50("DISABLED", "ΑμεΑ ≥67%", 50, true),
    DISABLED_COMPANION_50("DISABLED_COMPANION", "Συνοδός ΑμεΑ", 50, false),
    PERMANENT_RESIDENT_30("RESIDENT", "Μόνιμος κάτοικος", 30, true),
    STUDENT_25("STUDENT", "Φοιτητής", 25, true);

    public final String agencyCode, label;
    public final int percent;
    /** Απαιτεί αριθμό δικαιολογητικού (FR-PRIC-05). */
    public final boolean needsDocument;
    DiscountType(String agencyCode, String label, int percent, boolean needsDocument) {
        this.agencyCode = agencyCode; this.label = label; this.percent = percent; this.needsDocument = needsDocument;
    }
    public BigDecimal rate() { return BigDecimal.valueOf(percent).movePointLeft(2); }
    public static DiscountType fromAgency(String c) {
        if (c == null) return NONE;
        for (DiscountType d : values()) if (d.agencyCode.equals(c)) return d;
        return null;
    }
    @Override public String toString() { return label; }
}
