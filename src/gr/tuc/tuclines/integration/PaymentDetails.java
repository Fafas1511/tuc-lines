package gr.tuc.tuclines.integration;

/**
 * Στοιχεία πληρωμής που δίνει ο πελάτης. Τα πλήρη στοιχεία κάρτας (αριθμός/CVC) μεταφέρονται μόνο στη μνήμη προς
 * τον πάροχο και ΔΕΝ αποθηκεύονται ποτέ (ΜΛΑ-05). Για αποθηκευμένη κάρτα δίνεται μόνο το token του παρόχου.
 */
public record PaymentDetails(String method, String cardNumber, String expiryMonthYear, String cvv, String holderName,
                             String savedToken, String irisMobile) {
    public static PaymentDetails card(String pan, String exp, String cvv, String holder) { return new PaymentDetails("CARD", pan, exp, cvv, holder, null, null); }
    public static PaymentDetails savedCard(String token, String holder) { return new PaymentDetails("CARD", null, null, null, holder, token, null); }
    /** Πληρωμή από το πορτοφόλι TUC Lines του πελάτη (FR-CANC-07). */
    public static PaymentDetails wallet() { return new PaymentDetails("WALLET", null, null, null, null, null, null); }
    public static PaymentDetails iris(String mobile) { return new PaymentDetails("IRIS", null, null, null, null, null, mobile); }

    public String pan() { return cardNumber == null ? "" : cardNumber.replaceAll("[\\s-]", ""); }
    /** Μήνας λήξης από «ΜΜ/ΕΕ» ή «ΜΜ/ΕΕΕΕ». */
    public int expMonth() { return Integer.parseInt(expParts()[0].trim()); }
    public int expYear() {
        int y = Integer.parseInt(expParts()[1].trim());
        return y < 100 ? 2000 + y : y;
    }
    private String[] expParts() {
        String[] p = expiryMonthYear == null ? new String[0] : expiryMonthYear.split("/");
        if (p.length != 2) throw new IllegalArgumentException("Η λήξη κάρτας πρέπει να είναι ΜΜ/ΕΕ");
        return p;
    }
}
