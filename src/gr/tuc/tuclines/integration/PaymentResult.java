package gr.tuc.tuclines.integration;

/**
 * Αποτέλεσμα χρέωσης/ελέγχου/επιστροφής σε ενιαία μορφή, ανεξάρτητη από τον πάροχο.
 * UNKNOWN = δεν ξέρουμε αν έγινε (timeout/5xx/κομμένη απάντηση μετά τις επαναλήψεις): ΔΕΝ είναι απόρριψη.
 */
public record PaymentResult(Status status, String provider, String transactionId, String message, String reasonCode,
                            String last4, String token) {
    public enum Status { APPROVED, PENDING, DECLINED, UNKNOWN }

    public boolean approved() { return status == Status.APPROVED; }
    public static PaymentResult unknown(String provider, String message) { return new PaymentResult(Status.UNKNOWN, provider, null, message, null, null, null); }
    public static PaymentResult declined(String provider, String txId, String code, String message) { return new PaymentResult(Status.DECLINED, provider, txId, message, code, null, null); }
}
