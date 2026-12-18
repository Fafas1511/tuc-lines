package gr.tuc.tuclines.model;

/** Κατηγορία θέσης. Ο κωδικός agency είναι αυτός του Agency Service, ο legacy του παλιού προγράμματος. */
public enum AccommodationType {
    DECK("DECK", "ΚΑΤΑΣΤΡΩΜΑ", "Κατάστρωμα", 1),
    NUMBERED_SEAT("SEAT", "ΘΕΣΗ", "Αριθμημένη θέση", 1),
    CABIN_2BED("CABIN_2", "ΚΑΜΠΙΝΑ2", "Καμπίνα 2κλινη", 2),
    CABIN_4BED("CABIN_4", "ΚΑΜΠΙΝΑ4", "Καμπίνα 4κλινη", 4),
    /** Ένα κρεβάτι σε 4κλινη καμπίνα που μοιράζονται επιβάτες ίδιου φύλου (FR-ADM-07, Ιούλιος–Αύγουστος). */
    CABIN_4BED_BED("BED_4", "-", "Κρεβάτι σε 4κλινη (ίδιο φύλο)", 1);

    public final String agencyCode, legacyCode, label;
    public final int beds;
    AccommodationType(String agencyCode, String legacyCode, String label, int beds) {
        this.agencyCode = agencyCode; this.legacyCode = legacyCode; this.label = label; this.beds = beds;
    }
    public boolean isCabin() { return this == CABIN_2BED || this == CABIN_4BED; }
    public boolean isSharedBed() { return this == CABIN_4BED_BED; }
    public static AccommodationType fromAgency(String c) {
        for (AccommodationType t : values()) if (t.agencyCode.equals(c)) return t;
        return null;
    }
    public static AccommodationType fromLegacy(String c) {
        for (AccommodationType t : values()) if (t.legacyCode.equals(c)) return t;
        return null;
    }
    @Override public String toString() { return label; }
}
