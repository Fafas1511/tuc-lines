package gr.tuc.tuclines;

import gr.tuc.tuclines.integration.IPaymentGateway;
import gr.tuc.tuclines.integration.PaymentDetails;
import gr.tuc.tuclines.integration.PaymentResult;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * Πάροχος πληρωμών για τους αυτόματους ελέγχους χωρίς δίκτυο. Μιμείται τη συμπεριφορά του οδηγού:
 * κάρτα …9904 απορρίπτεται, …0507 «χάνει» την πρώτη απάντηση (άγνωστη έκβαση) αλλά η χρέωση έχει γίνει,
 * IRIS εκκρεμεί και κρίνεται στον 2ο έλεγχο (…02: ο πελάτης αρνείται), ίδιο κλειδί ⇒ ίδια συναλλαγή.
 */
public class FakePaymentGateway implements IPaymentGateway {
    private final String name;
    public final Map<String, BigDecimal> charges = new HashMap<>();      // κλειδί → ποσό (πραγματικές χρεώσεις)
    private final Map<String, String> keyToId = new HashMap<>();
    private final Map<String, Integer> irisChecks = new HashMap<>();
    private final Map<String, String> irisMobile = new HashMap<>();
    public final Map<String, BigDecimal> refunds = new HashMap<>();
    public boolean failRefunds;
    private int seq;

    public FakePaymentGateway(String name) { this.name = name; }
    @Override public String name() { return name; }
    @Override public boolean supports(String m) { return "CARD".equals(m) || ("IRIS".equals(m) && "ERMIS".equals(name)); }

    @Override public synchronized PaymentResult charge(BigDecimal amount, PaymentDetails d, String ref, String key, String desc) {
        if (keyToId.containsKey(key)) return status(keyToId.get(key));        // επανάληψη με ίδιο κλειδί
        String id = name + "-" + (++seq);
        if ("IRIS".equals(d.method())) {
            keyToId.put(key, id); irisChecks.put(id, 0); irisMobile.put(id, d.irisMobile());
            return new PaymentResult(PaymentResult.Status.PENDING, name, id, "Εκκρεμεί", null, null, null);
        }
        String pan = d.savedToken() != null ? "4000000000000002" : d.pan();
        if (pan.endsWith("9904")) return PaymentResult.declined(name, id, "insufficient_funds", "Ανεπαρκές υπόλοιπο");
        keyToId.put(key, id);
        charges.put(key, amount);
        // …0507: η χρέωση έγινε, αλλά η απάντηση «χάθηκε» (5xx/timeout μετά τις επαναλήψεις)
        if (pan.endsWith("0507")) return PaymentResult.unknown(name, "timeout");
        return new PaymentResult(PaymentResult.Status.APPROVED, name, id, "OK", null, pan.substring(pan.length() - 4), null);
    }

    @Override public synchronized PaymentResult status(String id) {
        if (irisChecks.containsKey(id)) {
            int n = irisChecks.merge(id, 1, Integer::sum);
            if (n < 2) return new PaymentResult(PaymentResult.Status.PENDING, name, id, "Εκκρεμεί", null, null, null);
            if (irisMobile.get(id).endsWith("02")) return PaymentResult.declined(name, id, "ARNISI_PELATI", "Απορρίψατε την πληρωμή");
            charges.put("iris:" + id, BigDecimal.ONE);
        }
        return new PaymentResult(PaymentResult.Status.APPROVED, name, id, "OK", null, null, null);
    }
    @Override public synchronized PaymentResult find(String ref, String key) {
        return keyToId.containsKey(key) ? status(keyToId.get(key)) : PaymentResult.declined(name, null, "not_found", "-");
    }
    @Override public synchronized PaymentResult refund(String id, BigDecimal amount, String key, String reason) {
        if (failRefunds) return PaymentResult.unknown(name, "HTTP 500");
        refunds.putIfAbsent(key, amount);
        return new PaymentResult(PaymentResult.Status.APPROVED, name, "RF-" + key, "OK", null, null, null);
    }
    @Override public PaymentResult tokenize(PaymentDetails c) {
        return new PaymentResult(PaymentResult.Status.APPROVED, name, null, "OK", null, c.pan().substring(c.pan().length() - 4), "tok_" + c.pan());
    }
}
