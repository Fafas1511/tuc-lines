package gr.tuc.tuclines;

import gr.tuc.plh302.mock.SimpleJson;
import gr.tuc.tuclines.config.AppSettings;
import gr.tuc.tuclines.dao.Json;
import gr.tuc.tuclines.integration.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Map;

/**
 * Έλεγχοι των adapters πληρωμών απέναντι στον ΠΡΑΓΜΑΤΙΚΟ mock server, με τα δοκιμαστικά στοιχεία του οδηγού (§5.1).
 * Χρειάζεται το κλειδί της ομάδας στο config/app.properties. Εκτέλεση: ./test.sh --live
 */
public class LiveGatewayTest {
    static int passed, failed;
    static final String RUN = "LT" + Long.toString(System.currentTimeMillis(), 36).toUpperCase();
    static int n;

    public static void main(String[] a) throws Exception {
        AppSettings settings = new AppSettings(Path.of("config", "app.properties"));
        if (!settings.hasApiKey()) { System.out.println("Δεν υπάρχει κλειδί ομάδας – παράλειψη ζωντανών ελέγχων."); return; }
        MockGateway gw = new MockGateway(settings);
        PelagosPayAdapter pelagos = new PelagosPayAdapter(gw);
        ErmisGateAdapter ermis = new ErmisGateAdapter(gw);
        BigDecimal ten = new BigDecimal("10.00");

        System.out.println("\n▶ PelagosPay (JSON, λεπτά, Idempotency-Key)");
        PaymentResult tok = pelagos.tokenize(card("4000000000000002"));
        check("token κάρτας (last4 0002)", tok.approved() && tok.token().startsWith("tok_") && "0002".equals(tok.last4()));
        String ref = ref();
        check("χρέωση με token → εγκρίθηκε", pelagos.charge(ten, PaymentDetails.savedCard(tok.token(), "T"), ref, ref + "-PAY-1", "t").approved());
        declined(pelagos, "4000000000009904", "insufficient_funds");
        declined(pelagos, "4000000000000069", "expired_card");
        declined(pelagos, "4000000000000028", "card_declined");
        for (String pan : new String[]{"4000000000000507", "4000000000000606", "4000000000000705"}) {
            String r = ref();
            PaymentResult res = pelagos.charge(ten, card(pan), r, r + "-PAY-1", "t");
            if (res.status() == PaymentResult.Status.UNKNOWN) res = pelagos.find(r, r + "-PAY-1");
            if (res.status() == PaymentResult.Status.UNKNOWN) res = pelagos.charge(ten, card(pan), r, r + "-PAY-1", "t");   // ίδιο κλειδί
            check("…" + pan.substring(12) + ": εγκρίθηκε (" + res.status() + ")", res.approved());
            check("…" + pan.substring(12) + ": ΜΙΑ επιτυχημένη χρέωση", succeededCharges(gw, r) == 1);
        }
        String r804 = ref();
        PaymentResult c804 = pelagos.charge(ten, card("4000000000000804"), r804, r804 + "-PAY-1", "t");
        PaymentResult rf = pelagos.refund(c804.transactionId(), new BigDecimal("4.00"), r804 + "-RF-1", "δοκιμή");
        if (rf.status() == PaymentResult.Status.UNKNOWN) rf = pelagos.refund(c804.transactionId(), new BigDecimal("4.00"), r804 + "-RF-1", "δοκιμή");
        PaymentResult rf2 = pelagos.refund(c804.transactionId(), new BigDecimal("4.00"), r804 + "-RF-1", "δοκιμή");
        check("…0804: η 1η επιστροφή αποτυγχάνει με 500, η επανάληψη πετυχαίνει", rf.approved());
        check("ίδιο κλειδί επιστροφής ⇒ ίδια επιστροφή (όχι διπλή)", rf2.approved() && rf2.transactionId().equals(rf.transactionId())
                && refunded(gw, c804.transactionId()) == 400);

        System.out.println("\n▶ ErmisGate (XML, «125,50», monadikos_kodikos)");
        String e1 = ref();
        PaymentResult ec = ermis.charge(new BigDecimal("125.50"), card("4000000000000002"), e1, e1 + "-PAY-1", "t");
        check("κάρτα → EGKRITHIKE", ec.approved() && ec.transactionId().startsWith("EG"));
        PaymentResult again = ermis.charge(new BigDecimal("125.50"), card("4000000000000002"), e1, e1 + "-PAY-1", "t");
        check("ίδιος monadikos_kodikos ⇒ ίδια συναλλαγή", again.transactionId().equals(ec.transactionId()));
        PaymentResult d = ermis.charge(ten, card("4000000000009904"), ref(), ref() + "-X", "t");
        check("…9904 → APORRIFTHIKE/ANEPARKES_YPOLOIPO", d.status() == PaymentResult.Status.DECLINED && "ANEPARKES_YPOLOIPO".equals(d.reasonCode()));
        PaymentResult e8 = ermis.charge(new BigDecimal("99.00"), card("4000000000000002"), e1, e1 + "-PAY-1", "t");
        check("ίδιος κωδικός με άλλα στοιχεία → SFALMA E08", e8.status() == PaymentResult.Status.DECLINED && "E08".equals(e8.reasonCode()));
        PaymentResult part = ermis.refund(ec.transactionId(), new BigDecimal("25.50"), e1 + "-RF-1", "Ακύρωση επιβάτη");
        check("μερική επιστροφή 25,50", part.approved());
        PaymentResult tooMuch = ermis.refund(ec.transactionId(), new BigDecimal("500.00"), e1 + "-RF-2", "x");
        check("επιστροφή > υπολοίπου → E06", tooMuch.status() == PaymentResult.Status.DECLINED && "E06".equals(tooMuch.reasonCode()));
        for (String pan : new String[]{"4000000000000507", "4000000000000705"}) {
            String r = ref();
            PaymentResult res = ermis.charge(ten, card(pan), r, r + "-PAY-1", "t");
            if (res.status() == PaymentResult.Status.UNKNOWN) res = ermis.find(r, r + "-PAY-1");
            check("Ermis …" + pan.substring(12) + ": εγκρίθηκε (" + res.status() + ")", res.approved());
        }

        System.out.println("\n▶ IRIS (ErmisGate, polling)");
        check("…01: 2 έλεγχοι εκκρεμεί, 3ος εγκρίθηκε", iris(ermis, "6912345601", 3) == PaymentResult.Status.APPROVED);
        check("…02: ο πελάτης αρνείται", iris(ermis, "6912345602", 3) == PaymentResult.Status.DECLINED);
        check("…04: ανεπαρκές υπόλοιπο", iris(ermis, "6912345604", 3) == PaymentResult.Status.DECLINED);
        check("…05: κομμένο XML στον 1ο έλεγχο (άγνωστη ≠ απόρριψη), μετά έγκριση", iris(ermis, "6912345605", 3) == PaymentResult.Status.APPROVED);
        String rs = ref();
        PaymentResult p3 = ermis.charge(ten, PaymentDetails.iris("6912345603"), rs, rs + "-PAY-1", "t");
        ermis.sandboxIris(p3.transactionId(), true);
        check("sandbox: ο πελάτης εγκρίνει → EGKRITHIKE", ermis.status(p3.transactionId()).approved());

        System.out.println("\n" + passed + " ζωντανοί έλεγχοι πέτυχαν, " + failed + " απέτυχαν");
        System.exit(failed == 0 ? 0 : 1);
    }

    static PaymentResult.Status iris(ErmisGateAdapter ermis, String mobile, int maxChecks) {
        String r = ref();
        PaymentResult p = ermis.charge(BigDecimal.TEN, PaymentDetails.iris(mobile), r, r + "-PAY-1", "t");
        if (p.status() != PaymentResult.Status.PENDING) return p.status();
        for (int i = 0; i < maxChecks + 1; i++) {
            PaymentResult s = ermis.status(p.transactionId());
            System.out.println("    έλεγχος " + (i + 1) + ": " + s.status() + (s.reasonCode() == null ? "" : " " + s.reasonCode()));
            if (s.status() == PaymentResult.Status.APPROVED || s.status() == PaymentResult.Status.DECLINED) return s.status();
        }
        return PaymentResult.Status.PENDING;
    }
    static void declined(PelagosPayAdapter p, String pan, String code) {
        String r = ref();
        PaymentResult res = p.charge(BigDecimal.TEN, card(pan), r, r + "-PAY-1", "t");
        check("…" + pan.substring(12) + " → απόρριψη " + code + " («" + res.message() + "»)", res.status() == PaymentResult.Status.DECLINED && code.equals(res.reasonCode()));
    }
    static long succeededCharges(MockGateway gw, String ref) throws Exception {
        Map<String, Object> l = gw.call("find", c -> c.pelagosFindCharges(ref), MockGateway.jsonWith("data"));
        return Json.list(l, "data").stream().filter(c -> "succeeded".equals(Json.str(c, "status"))).count();
    }
    static int refunded(MockGateway gw, String charge) throws Exception {
        return Json.integer(gw.call("get", c -> c.pelagosGetCharge(charge), body -> SimpleJson.parseObject(body)), "amount_refunded", -1);
    }
    static PaymentDetails card(String pan) { return PaymentDetails.card(pan, "12/30", "123", "TEST USER"); }
    static String ref() { return RUN + "-" + (++n); }
    static void check(String what, boolean ok) {
        if (ok) { passed++; System.out.println("  ✔ " + what); } else { failed++; System.out.println("  ✘ " + what); }
    }
}
