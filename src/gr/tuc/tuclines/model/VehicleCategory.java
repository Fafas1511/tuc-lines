package gr.tuc.tuclines.model;

/** Κατηγορίες οχημάτων. Online οι πελάτες κλείνουν μόνο συνοδευόμενα επιβατικά (FR-BK-04). */
public enum VehicleCategory {
    CAR("CAR", "ΙΧ", "Επιβατικό (ΙΧ)", true),
    MOTORCYCLE("MOTO", "ΜΟΤΟ", "Μοτοσυκλέτα", true),
    CAMPER("CAMPER", "ΤΡΟΧΟΣΠΙΤΟ", "Τροχόσπιτο", true),
    TRUCK("TRUCK", "ΦΟΡΤΗΓΟ", "Φορτηγό", false);

    public final String agencyCode, legacyCode, label;
    public final boolean bookableOnline;
    VehicleCategory(String agencyCode, String legacyCode, String label, boolean online) {
        this.agencyCode = agencyCode; this.legacyCode = legacyCode; this.label = label; this.bookableOnline = online;
    }
    public static VehicleCategory fromAgency(String c) {
        for (VehicleCategory v : values()) if (v.agencyCode.equals(c)) return v;
        return null;
    }
    public static VehicleCategory fromLegacy(String c) {
        for (VehicleCategory v : values()) if (v.legacyCode.equals(c)) return v;
        return null;
    }
    @Override public String toString() { return label; }
}
