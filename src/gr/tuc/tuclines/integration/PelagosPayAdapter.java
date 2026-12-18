package gr.tuc.tuclines.integration;

import gr.tuc.plh302.mock.SimpleJson;
import gr.tuc.tuclines.dao.Json;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * [PATTERN: Object Adapter – Adapter] PelagosPay (κάρτες): JSON snake_case, ποσά σε λεπτά, κεφαλίδα Idempotency-Key.
 * Απόρριψη κάρτας = HTTP 402 με {"error": {"code", "message", "charge"}}· λάθος αιτήματος = 400/404/409.
 * Οι επαναλήψεις του MockGateway (5xx, timeout, κομμένο JSON) στέλνουν ΙΔΙΟ κλειδί, άρα δεν χρεώνουν δύο φορές.
 */
public class PelagosPayAdapter implements IPaymentGateway {
    public static final String NAME = "PELAGOS";
    private final MockGateway gateway;

    public PelagosPayAdapter(MockGateway gateway) { this.gateway = gateway; }

    @Override public String name() { return NAME; }
    @Override public boolean supports(String method) { return "CARD".equals(method); }

    @Override public PaymentResult tokenize(PaymentDetails d) {
        Map<String, Object> card = cardJson(d);
        Map<String, Object> body = Json.obj();
        body.put("card", card);
        try {
            Map<String, Object> tok = gateway.call("pelagosCreateToken", c -> c.pelagosCreateToken(SimpleJson.write(body)), MockGateway.jsonWith("id", "card"));
            Map<String, Object> cm = Json.map(tok, "card");
            return new PaymentResult(PaymentResult.Status.APPROVED, NAME, null, "Η κάρτα αποθηκεύτηκε", null,
                    Json.str(cm, "last4"), Json.str(tok, "id"));
        } catch (ServiceUnavailableException e) {
            return fail(e, null);
        }
    }

    @Override public PaymentResult charge(BigDecimal amount, PaymentDetails d, String reference, String key, String description) {
        Map<String, Object> body = Json.obj();
        body.put("amount", cents(amount));
        body.put("currency", "eur");
        if (d.savedToken() != null) body.put("source", d.savedToken());
        else body.put("card", cardJson(d));
        body.put("reference", reference);
        body.put("description", description);
        String json = SimpleJson.write(body);
        try {
            return charge(gateway.call("pelagosCreateCharge", c -> c.pelagosCreateCharge(json, key), MockGateway.jsonWith("id", "status")));
        } catch (ServiceUnavailableException e) {
            return fail(e, null);
        }
    }

    @Override public PaymentResult status(String chargeId) {
        try {
            return charge(gateway.call("pelagosGetCharge", c -> c.pelagosGetCharge(chargeId), MockGateway.jsonWith("id", "status")));
        } catch (ServiceUnavailableException e) {
            return fail(e, chargeId);
        }
    }

    /** Μετά από αβέβαιη έκβαση: υπάρχει επιτυχημένη χρέωση με αυτή την αναφορά; */
    @Override public PaymentResult find(String reference, String key) {
        try {
            Map<String, Object> list = gateway.call("pelagosFindCharges", c -> c.pelagosFindCharges(reference), MockGateway.jsonWith("data"));
            for (Map<String, Object> ch : Json.list(list, "data"))
                if ("succeeded".equals(Json.str(ch, "status")) && Json.integer(ch, "amount_refunded", 0) == 0) return charge(ch);
            return PaymentResult.declined(NAME, null, "not_found", "Δεν βρέθηκε χρέωση");
        } catch (ServiceUnavailableException e) {
            return fail(e, null);
        }
    }

    @Override public PaymentResult refund(String chargeId, BigDecimal amount, String key, String reason) {
        Map<String, Object> body = Json.obj();
        body.put("charge", chargeId);
        if (amount != null) body.put("amount", cents(amount));
        body.put("reason", reason);
        String json = SimpleJson.write(body);
        try {
            Map<String, Object> r = gateway.call("pelagosCreateRefund", c -> c.pelagosCreateRefund(json, key), MockGateway.jsonWith("id", "status"));
            return "succeeded".equals(Json.str(r, "status"))
                    ? new PaymentResult(PaymentResult.Status.APPROVED, NAME, Json.str(r, "id"), "Επιστροφή ολοκληρώθηκε", null, null, null)
                    : PaymentResult.declined(NAME, Json.str(r, "id"), Json.str(r, "status"), "Η επιστροφή δεν ολοκληρώθηκε");
        } catch (ServiceUnavailableException e) {
            return fail(e, chargeId);
        }
    }

    private PaymentResult charge(Map<String, Object> ch) {
        String id = Json.str(ch, "id"), st = Json.str(ch, "status");
        Map<String, Object> card = Json.map(ch, "card");
        String last4 = card == null ? null : Json.str(card, "last4");
        return switch (String.valueOf(st)) {
            case "succeeded" -> new PaymentResult(PaymentResult.Status.APPROVED, NAME, id, "Εγκρίθηκε", null, last4, null);
            case "pending" -> new PaymentResult(PaymentResult.Status.PENDING, NAME, id, "Σε εξέλιξη", null, last4, null);
            default -> PaymentResult.declined(NAME, id, Json.str(ch, "failure_code"), PaymentMessages.reason(Json.str(ch, "failure_code"), Json.str(ch, "failure_message")));
        };
    }

    /** 402 = απόρριψη κάρτας, 400/404/409 = λάθος αιτήματος (μόνιμα)· transient = άγνωστη έκβαση. */
    private PaymentResult fail(ServiceUnavailableException e, String txId) {
        if (e.isTransientFailure()) return PaymentResult.unknown(NAME, e.getMessage());
        String code = null, msg = null, charge = txId;
        try {
            Map<String, Object> err = Json.map(SimpleJson.parseObject(e.getBody()), "error");
            if (err != null) { code = Json.str(err, "code"); msg = Json.str(err, "message"); if (err.get("charge") != null) charge = Json.str(err, "charge"); }
        } catch (RuntimeException ignored) { }
        if (e.getStatus() == 409) return PaymentResult.declined(NAME, charge, "idempotency_conflict", "Σύγκρουση κλειδιού επανάληψης (409)");
        return PaymentResult.declined(NAME, charge, code == null ? "http_" + e.getStatus() : code, PaymentMessages.reason(code, msg));
    }

    private static Map<String, Object> cardJson(PaymentDetails d) {
        Map<String, Object> card = Json.obj();
        card.put("number", d.pan());
        card.put("exp_month", d.expMonth());
        card.put("exp_year", d.expYear());
        card.put("cvc", d.cvv());
        if (d.holderName() != null) card.put("holder_name", d.holderName());
        return card;
    }
    static long cents(BigDecimal a) { return a.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact(); }
}
