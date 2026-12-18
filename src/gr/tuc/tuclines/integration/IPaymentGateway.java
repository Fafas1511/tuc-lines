package gr.tuc.tuclines.integration;

import java.math.BigDecimal;

/**
 * [PATTERN: Object Adapter – Target] Πάροχος πληρωμών όπως τον βλέπει ο PaymentController. Οι δύο πάροχοι του
 * mock server (PelagosPay: JSON/λεπτά/Idempotency-Key, ErmisGate: XML/«125,50»/monadikos_kodikos) προσαρμόζονται εδώ.
 * [PATTERN: Factory Method – Product] Τα concrete products δημιουργούνται από την {@link PaymentAdapterFactory}.
 *
 * Όλες οι κλήσεις είναι ασφαλείς σε επανάληψη: ίδιο κλειδί ⇒ ίδια συναλλαγή, ποτέ δεύτερη χρέωση/επιστροφή.
 */
public interface IPaymentGateway {
    String name();
    boolean supports(String method);

    /** Χρέωση. Για IRIS το αποτέλεσμα είναι πάντα PENDING· η οριστική κατάσταση έρχεται με {@link #status}. */
    PaymentResult charge(BigDecimal amount, PaymentDetails details, String reference, String idempotencyKey, String description);
    /** Τρέχουσα κατάσταση μιας συναλλαγής (για IRIS κάθε κλήση είναι ένας έλεγχος). */
    PaymentResult status(String transactionId);
    /** Αναζήτηση με το δικό μας κλειδί/αναφορά, όταν δεν ξέρουμε αν η χρέωση έγινε. */
    PaymentResult find(String reference, String idempotencyKey);
    /** Επιστροφή χρημάτων στο αρχικό μέσο. */
    PaymentResult refund(String transactionId, BigDecimal amount, String idempotencyKey, String reason);
    /** Tokenization κάρτας για αποθήκευση στο προφίλ (αν το υποστηρίζει ο πάροχος). */
    default PaymentResult tokenize(PaymentDetails card) {
        return PaymentResult.declined(name(), null, "unsupported", "Ο πάροχος " + name() + " δεν αποθηκεύει κάρτες");
    }
}
