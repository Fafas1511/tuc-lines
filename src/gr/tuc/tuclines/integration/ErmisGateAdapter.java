package gr.tuc.tuclines.integration;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;

/**
 * [PATTERN: Object Adapter – Adapter] ErmisGate (κάρτες και IRIS): XML με ελληνικές ετικέτες, ποσά «125,50»,
 * υποχρεωτικός monadikos_kodikos (ίδιος κωδικός ⇒ ίδια συναλλαγή). Τα επιχειρηματικά σφάλματα έρχονται με HTTP 200
 * και {@code <apotelesma>SFALMA</apotelesma>}. Το IRIS ξεκινά πάντα EKKREMEI και κρίνεται με {@link #status} (polling).
 */
public class ErmisGateAdapter implements IPaymentGateway {
    public static final String NAME = "ERMIS";
    private final MockGateway gateway;

    public ErmisGateAdapter(MockGateway gateway) { this.gateway = gateway; }

    @Override public String name() { return NAME; }
    @Override public boolean supports(String method) { return "CARD".equals(method) || "IRIS".equals(method); }

    @Override public PaymentResult charge(BigDecimal amount, PaymentDetails d, String reference, String key, String description) {
        StringBuilder x = new StringBuilder("<pliromi>");
        tag(x, "monadikos_kodikos", key);
        tag(x, "methodos", "IRIS".equals(d.method()) ? "IRIS" : "KARTA");
        tag(x, "poso", money(amount));
        tag(x, "nomisma", "EUR");
        tag(x, "perigrafi", description);
        if ("IRIS".equals(d.method())) {
            x.append("<iris>");
            tag(x, "kinito", d.irisMobile() == null ? "" : d.irisMobile().replaceAll("\\s", ""));
            x.append("</iris>");
        } else {
            x.append("<karta>");
            tag(x, "arithmos", d.pan());
            tag(x, "lixi", String.format("%02d/%d", d.expMonth(), d.expYear()));
            tag(x, "cvv", d.cvv());
            tag(x, "katoxos", d.holderName());
            x.append("</karta>");
        }
        x.append("</pliromi>");
        String xml = x.toString();
        return call("ermisCreatePayment", c -> c.ermisCreatePayment(xml), null);
    }

    @Override public PaymentResult status(String kodikos) { return call("ermisGetPayment", c -> c.ermisGetPayment(kodikos), kodikos); }

    @Override public PaymentResult find(String reference, String key) { return call("ermisFindPayment", c -> c.ermisFindPayment(key), null); }

    @Override public PaymentResult refund(String kodikos, BigDecimal amount, String key, String reason) {
        StringBuilder x = new StringBuilder("<epistrofi>");
        tag(x, "monadikos_kodikos", key);
        if (amount != null) tag(x, "poso", money(amount));
        tag(x, "aitiologia", reason);
        x.append("</epistrofi>");
        String xml = x.toString();
        PaymentResult r = call("ermisRefund", c -> c.ermisRefund(kodikos, xml), kodikos);
        // Η απάντηση περιέχει την επιστροφή και την ενημερωμένη πληρωμή (MERIKI_EPISTROFI/EPISTRAFIKE) → επιτυχία
        return r.status() == PaymentResult.Status.APPROVED ? new PaymentResult(PaymentResult.Status.APPROVED, NAME, r.transactionId(),
                "Επιστροφή ολοκληρώθηκε", null, null, null) : r;
    }

    private PaymentResult call(String what, MockGateway.Call call, String txId) {
        try {
            Document doc = gateway.call(what, call, ErmisGateAdapter::parse);
            Element root = doc.getDocumentElement();
            String apotelesma = text(root, "apotelesma");
            if ("SFALMA".equals(apotelesma)) {
                Element err = first(root, "sfalma");
                String code = err == null ? null : err.getAttribute("kodikos");
                return PaymentResult.declined(NAME, txId, code, PaymentMessages.reason(code, err == null ? "Σφάλμα ErmisGate" : err.getTextContent().trim()));
            }
            Element s = first(root, "synallagi");
            if (s == null) return PaymentResult.unknown(NAME, what + ": λείπει <synallagi>");
            String kod = s.getAttribute("kodikos"), st = s.getAttribute("katastasi"), aitia = s.getAttribute("aitia");
            String meso = s.getAttribute("meso");
            String last4 = meso.contains("****") ? meso.substring(meso.indexOf("****") + 4) : null;
            return switch (st) {
                case "EGKRITHIKE", "MERIKI_EPISTROFI", "EPISTRAFIKE" -> new PaymentResult(PaymentResult.Status.APPROVED, NAME, kod, "Εγκρίθηκε", null, last4, null);
                case "EKKREMEI" -> new PaymentResult(PaymentResult.Status.PENDING, NAME, kod, "Αναμονή έγκρισης στην εφαρμογή της τράπεζας", null, last4, null);
                case "APORRIFTHIKE", "ELIXE" -> PaymentResult.declined(NAME, kod, aitia.isBlank() ? st : aitia, PaymentMessages.reason(aitia.isBlank() ? null : aitia,
                        "ELIXE".equals(st) ? "Η πληρωμή έληξε" : "Η πληρωμή απορρίφθηκε"));
                default -> PaymentResult.unknown(NAME, "Άγνωστη κατάσταση " + st);
            };
        } catch (ServiceUnavailableException e) {
            // Timeout/5xx/κομμένο XML ≠ απόρριψη: η κατάσταση είναι άγνωστη και ελέγχεται ξανά
            return e.isTransientFailure() ? PaymentResult.unknown(NAME, e.getMessage())
                    : PaymentResult.declined(NAME, txId, "http_" + e.getStatus(), e.getMessage());
        }
    }

    private static Document parse(String body) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            javax.xml.parsers.DocumentBuilder db = f.newDocumentBuilder();
            db.setErrorHandler(null);   // τα σφάλματα χειρίζονται ως «άκυρη απάντηση», όχι εκτύπωση στην κονσόλα
            Document d = db.parse(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
            if (!"apantisi".equals(d.getDocumentElement().getTagName())) throw new IllegalArgumentException("δεν είναι <apantisi>");
            String ap = text(d.getDocumentElement(), "apotelesma");
            if (!"OK".equals(ap) && !"SFALMA".equals(ap)) throw new IllegalArgumentException("άκυρο <apotelesma>");
            return d;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("άκυρο XML: " + e.getMessage());
        }
    }
    private static Element first(Element root, String tag) {
        NodeList nl = root.getElementsByTagName(tag);
        return nl.getLength() == 0 ? null : (Element) nl.item(0);
    }
    private static String text(Element root, String tag) {
        Element e = first(root, tag);
        return e == null ? null : e.getTextContent().trim();
    }
    private static void tag(StringBuilder sb, String tag, String value) {
        sb.append('<').append(tag).append('>').append(esc(value == null ? "" : value)).append("</").append(tag).append('>');
    }
    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    static String money(BigDecimal a) { return a.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ','); }

    /** Εργαλείο δοκιμών (όχι επιχειρησιακή λογική): ο «πελάτης» εγκρίνει/απορρίπτει IRIS στην εφαρμογή της τράπεζας. */
    public String sandboxIris(String kodikos, boolean approve) throws ServiceUnavailableException {
        return gateway.call("ermisSandboxIris", c -> c.ermisSandboxIris(kodikos, approve ? "EGKRISI" : "APORRIPSI"), b -> b);
    }
}
