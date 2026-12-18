package gr.tuc.tuclines.service;

import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.integration.*;
import gr.tuc.tuclines.model.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * Πληρωμές και επιστροφές πελατών μέσω των παρόχων (UC-06, FR-PAY-01..08, FR-CANC-05).
 *
 * Κανόνες (οδηγός υπηρεσιών §5):
 *  - Κάθε χρέωση έχει κλειδί επανάληψης {@code <κράτηση>-PAY-<n>}. Το n αλλάζει ΜΟΝΟ μετά από οριστική απόρριψη, οπότε
 *    μια επανάληψη μετά από timeout/5xx/κομμένη απάντηση δεν χρεώνει ποτέ δεύτερη φορά.
 *  - Άγνωστη έκβαση ≠ απόρριψη: αναζητείται η χρέωση με την αναφορά/κλειδί μας (pelagosFindCharges / ermisFindPayment).
 *  - IRIS: η πληρωμή ξεκινά «σε εκκρεμότητα»· η κατάσταση ελέγχεται κατά διαστήματα (polling) χωρίς να μπλοκάρει η GUI,
 *    και όσο εκκρεμεί οι θέσεις μένουν δεσμευμένες.
 *  - Επιστροφές: καταγράφονται ως «οφειλόμενες» μέσα στη συναλλαγή της ακύρωσης και εκτελούνται ΕΚΤΟΣ κλειδώματος με
 *    κλειδί {@code <κράτηση>-RF-<n>}· αν ο πάροχος δεν απαντήσει, ξαναδοκιμάζονται αυτόματα.
 *  - Οι κλήσεις δικτύου γίνονται πάντα εκτός του κλειδώματος δεδομένων.
 */
public class PaymentController {
    public enum Outcome { CONFIRMED, PENDING }
    public record PayOutcome(Outcome outcome, Booking booking, String message) { }
    public record PaymentRequest(PaymentDetails details, boolean invoice, String billingName, String billingAddress,
                                 String company, String vat, String taxOffice, boolean saveCard) { }
    /** Μέγιστη αναμονή έγκρισης IRIS (εικονικός χρόνος) πριν λήξει κανονικά η δέσμευση. */
    public static final int IRIS_MAX_WAIT_MINUTES = 30;

    private final ServiceContext ctx;
    private final LedgerService ledger;

    public PaymentController(ServiceContext ctx) {
        this.ctx = ctx;
        this.ledger = new LedgerService(ctx);
    }

    // ------------------------------------------------------------------ Χρέωση
    public PayOutcome pay(String customerId, String code, PaymentRequest req) {
        record Prep(BigDecimal amount, String key) { }
        Prep prep = ctx.db.tx(() -> {
            Booking b = own(customerId, code);
            if (b.getStatus() != BookingStatus.PENDING_PAYMENT) throw new BusinessException("Η κράτηση δεν αναμένει πληρωμή");
            if (b.getPendingPaymentId() != null) throw new BusinessException("Εκκρεμεί ήδη πληρωμή IRIS για την κράτηση – εγκρίνετέ την στην εφαρμογή της τράπεζάς σας");
            if (!ctx.now().isBefore(b.getExpiresAt())) throw new BusinessException("Η δέσμευση των 15 λεπτών έληξε");
            if (blank(req.billingName()) || blank(req.billingAddress()))
                throw new BusinessException("Συμπληρώστε ονοματεπώνυμο και διεύθυνση χρέωσης (FR-PAY-05)");
            if (req.invoice() && (blank(req.company()) || req.vat() == null || !req.vat().trim().matches("\\d{9}")))
                throw new BusinessException("Για τιμολόγιο απαιτούνται επωνυμία και έγκυρος ΑΦΜ (9 ψηφία)");
            validate(req.details());
            b.setInvoiceOrReceipt(req.invoice() ? "INVOICE" : "RECEIPT");
            b.setBillingName(req.billingName()); b.setBillingAddress(req.billingAddress());
            b.setBillingCompany(req.company()); b.setBillingVat(req.vat()); b.setBillingTaxOffice(req.taxOffice());
            ctx.db.bookings.save(b);
            return new Prep(b.getTotalAmount(), code + "-PAY-" + b.getPaymentAttempt());
        });

        PaymentDetails details = req.details();
        SavedPaymentMethod toSave = null;
        // Αποθήκευση κάρτας: πρώτα token στον πάροχο, και η χρέωση γίνεται με το token (ποτέ αριθμός κάρτας στο δίσκο)
        if (req.saveCard() && "CARD".equals(details.method()) && details.savedToken() == null) {
            PaymentResult t = ctx.payments.getAdapter(PelagosPayAdapter.NAME).tokenize(details);
            if (t.approved()) {
                toSave = new SavedPaymentMethod(null, "CARD", details.holderName(), t.last4(), t.token(), details.expiryMonthYear(), null);
                details = PaymentDetails.savedCard(t.token(), details.holderName());
            } else if (t.status() == PaymentResult.Status.DECLINED) {
                throw new BusinessException("Η κάρτα δεν έγινε δεκτή: " + t.message());
            }
        }
        IPaymentGateway gw = ctx.payments.forPayment(details);
        PaymentResult r = gw.charge(prep.amount(), details, code, prep.key(), "Κράτηση " + code);
        if (r.status() == PaymentResult.Status.UNKNOWN) {
            PaymentResult found = gw.find(code, prep.key());
            if (found.status() == PaymentResult.Status.APPROVED || found.status() == PaymentResult.Status.PENDING) r = found;
        }
        return handle(customerId, code, gw.name(), details.method(), prep.amount(), r, toSave);
    }

    private PayOutcome handle(String customerId, String code, String provider, String method, BigDecimal amount,
                              PaymentResult r, SavedPaymentMethod toSave) {
        switch (r.status()) {
            case UNKNOWN -> throw new BusinessException("Δεν ήταν δυνατό να επιβεβαιωθεί η πληρωμή (ο πάροχος δεν απάντησε). "
                    + "Πατήστε ξανά «Πληρωμή»: η επανάληψη ΔΕΝ θα σας χρεώσει δεύτερη φορά.");
            case DECLINED -> {
                ctx.db.tx(() -> { Booking b = load(code); b.setPaymentAttempt(b.getPaymentAttempt() + 1); ctx.db.bookings.save(b); });
                throw new BusinessException("Η πληρωμή απορρίφθηκε: " + r.message() + ". Μπορείτε να ξαναδοκιμάσετε όσο διαρκεί η δέσμευση (FR-PAY-08).");
            }
            case PENDING -> {
                Booking b = ctx.db.tx(() -> {
                    Booking x = load(code);
                    x.setPendingPaymentId(r.transactionId());
                    x.setPendingPaymentSince(ctx.now());
                    x.setPaymentProvider(provider);
                    x.setPaymentMethod(method);
                    ctx.db.bookings.save(x);
                    return x;
                });
                return new PayOutcome(Outcome.PENDING, b, "Εγκρίνετε την πληρωμή των " + ServiceContext.eur(amount) + " στην εφαρμογή της τράπεζάς σας.");
            }
            default -> {
                Booking b = finalizePayment(code, provider, method, amount, r, toSave, customerId);
                return new PayOutcome(Outcome.CONFIRMED, b, "Η πληρωμή εγκρίθηκε");
            }
        }
    }

    /** Ένας έλεγχος κατάστασης για εκκρεμή πληρωμή IRIS (καλείται από χρονόμετρο της GUI ή από τον χρονοπρογραμματιστή). */
    public PayOutcome checkPending(String code) {
        record P(String id, String provider, String method, BigDecimal amount, String customer) { }
        P p = ctx.db.read(() -> {
            Booking b = load(code);
            return b.getPendingPaymentId() == null ? null
                    : new P(b.getPendingPaymentId(), b.getPaymentProvider(), b.getPaymentMethod(), b.getTotalAmount(), b.getCustomerId());
        });
        if (p == null) {
            Booking b = ctx.db.read(() -> load(code));
            return new PayOutcome(b.getStatus() == BookingStatus.PENDING_PAYMENT ? Outcome.PENDING : Outcome.CONFIRMED, b, null);
        }
        PaymentResult r = ctx.payments.getAdapter(p.provider()).status(p.id());
        return switch (r.status()) {
            case PENDING, UNKNOWN -> new PayOutcome(Outcome.PENDING, ctx.db.read(() -> load(code)),
                    r.status() == PaymentResult.Status.UNKNOWN ? "Η κατάσταση δεν είναι διαθέσιμη – νέος έλεγχος σε λίγο" : r.message());
            case DECLINED -> {
                ctx.db.tx(() -> {
                    Booking b = load(code);
                    b.setPendingPaymentId(null); b.setPendingPaymentSince(null);
                    b.setPaymentAttempt(b.getPaymentAttempt() + 1);
                    ctx.db.bookings.save(b);
                });
                throw new BusinessException("Η πληρωμή IRIS δεν ολοκληρώθηκε: " + r.message() + ".");
            }
            case APPROVED -> new PayOutcome(Outcome.CONFIRMED, finalizePayment(code, p.provider(), p.method(), p.amount(), r, null, p.customer()), "Η πληρωμή εγκρίθηκε");
        };
    }

    /** Οριστικοποίηση μετά από έγκριση· αν η δέσμευση έληξε στο μεταξύ, η χρέωση επιστρέφεται αυτόματα. */
    private Booking finalizePayment(String code, String provider, String method, BigDecimal amount, PaymentResult r,
                                    SavedPaymentMethod toSave, String customerId) {
        boolean late = ctx.db.tx(() -> {
            Booking b = load(code);
            b.setPendingPaymentId(null); b.setPendingPaymentSince(null);
            b.setPaymentProvider(provider);
            b.setPaymentMethod(method);
            b.setPaymentReference(r.transactionId());
            ledger.record(TransactionType.PAYMENT, method + "/" + provider, amount, code, null, r.transactionId(), "Πληρωμή κράτησης " + code);
            if (b.getStatus() != BookingStatus.PENDING_PAYMENT) {
                // Έγκριση που ήρθε μετά τη λήξη/ακύρωση της δέσμευσης: επιστροφή ολόκληρου του ποσού
                queueRefund(b, amount, "Η πληρωμή εγκρίθηκε μετά τη λήξη της δέσμευσης");
                ctx.db.bookings.save(b);
                return true;
            }
            b.confirmPayment();
            b.setConfirmedAt(ctx.now());
            ctx.db.bookings.save(b);
            if (toSave != null && customerId != null) {
                Customer c = ctx.db.customers.find(customerId).orElseThrow();
                if (c.getSavedPaymentMethods().stream().noneMatch(m -> toSave.paymentGatewayToken().equals(m.paymentGatewayToken()))) {
                    c.getSavedPaymentMethods().add(new SavedPaymentMethod(ctx.newId("PM"), toSave.method(), toSave.holderName(), toSave.last4Digits(),
                            toSave.paymentGatewayToken(), toSave.expiryMonthYear(), null));
                    ctx.db.customers.save(c);
                }
            }
            ctx.publish(DomainEvent.of(DomainEvent.Type.BOOKING_CONFIRMED, b.getTripId(), code, null));
            return false;
        });
        if (late) {
            settleRefunds(code);
            throw new BusinessException("Η δέσμευση έληξε πριν εγκριθεί η πληρωμή· το ποσό επιστρέφεται στο μέσο πληρωμής σας.");
        }
        return ctx.db.read(() -> load(code));
    }

    /** Έλεγχος όλων των εκκρεμών πληρωμών IRIS (χρονοπρογραμματιστής – και αν ο πελάτης έκλεισε το παράθυρο). */
    public int pollAllPending() {
        List<String> codes = ctx.db.read(() -> ctx.db.bookings.findWhere(b -> b.getPendingPaymentId() != null).stream().map(Booking::getBookingCode).toList());
        int resolved = 0;
        for (String c : codes) {
            try { if (checkPending(c).outcome() == Outcome.CONFIRMED) resolved++; }
            catch (BusinessException e) { resolved++; }
        }
        return resolved;
    }

    // ------------------------------------------------------------------ Επιστροφές
    /** Μέσα στη συναλλαγή ακύρωσης: καταγραφή οφειλόμενης επιστροφής (εκτελείται από {@link #settleRefunds}). */
    void queueRefund(Booking b, BigDecimal amount, String reason) {
        if (amount.signum() <= 0) return;
        b.setPendingRefundAmount(b.getPendingRefundAmount().add(amount));
        b.setPendingRefundReason(reason);
    }

    /** Εκτέλεση οφειλόμενης επιστροφής στον πάροχο της αρχικής χρέωσης. Επιστρέφει true αν δεν απομένει τίποτα. */
    public boolean settleRefunds(String code) {
        record R(BigDecimal amount, String provider, String charge, String key, String reason, String method, boolean hadError) { }
        R r = ctx.db.read(() -> {
            Booking b = load(code);
            if (b.getPendingRefundAmount().signum() <= 0 || b.getPaymentReference() == null) return null;
            return new R(b.getPendingRefundAmount(), b.getPaymentProvider(), b.getPaymentReference(), code + "-RF-" + (b.getRefundSeq() + 1),
                    b.getPendingRefundReason(), b.getPaymentMethod(), b.getRefundError() != null);
        });
        if (r == null) return true;
        PaymentResult res = ctx.payments.getAdapter(r.provider()).refund(r.charge(), r.amount(), r.key(), r.reason());
        return ctx.db.tx(() -> {
            Booking b = load(code);
            if (res.approved()) {
                ledger.record(TransactionType.REFUND, r.method() + "/" + r.provider(), r.amount(), code, null, res.transactionId(), r.reason());
                b.setPendingRefundAmount(b.getPendingRefundAmount().subtract(r.amount()));
                b.setRefundSeq(b.getRefundSeq() + 1);
                b.setRefundError(null);
                ctx.db.bookings.save(b);
                return b.getPendingRefundAmount().signum() <= 0;
            }
            b.setRefundError(res.message());
            ctx.db.bookings.save(b);
            if (res.status() == PaymentResult.Status.DECLINED && !r.hadError())
                ctx.publish(DomainEvent.of(DomainEvent.Type.ADMIN_ALERT, b.getTripId(), code, "Ο πάροχος " + r.provider() + " απέρριψε επιστροφή "
                        + ServiceContext.eur(r.amount()) + " για την κράτηση " + code + ": " + res.message() + ". Απαιτείται έλεγχος."));
            return false;
        });
    }

    /** Νέα προσπάθεια για όλες τις οφειλόμενες επιστροφές (κάθε βήμα / κάθε 30''). */
    public int settleAllRefunds() {
        List<String> codes = ctx.db.read(() -> ctx.db.bookings.findWhere(b -> b.getPendingRefundAmount().signum() > 0 && !b.isAgencyBooking())
                .stream().map(Booking::getBookingCode).toList());
        int done = 0;
        for (String c : codes) if (settleRefunds(c)) done++;
        return done;
    }

    /** Επιστροφή στο πορτοφόλι αντί για το αρχικό μέσο (επιλογή πελάτη κατά την ακύρωση) – άμεση, μέσα στη συναλλαγή. */
    void refundToWallet(Booking b, BigDecimal amount, String reason) {
        if (amount.signum() <= 0) return;
        String key = b.getBookingCode() + "-WL-" + (b.getRefundSeq() + 1);
        ledger.record(TransactionType.REFUND, "WALLET", amount, b.getBookingCode(), null, key, reason + " (πίστωση πορτοφολιού)");
        ((WalletPaymentGateway) ctx.payments.getAdapter(WalletPaymentGateway.NAME)).credit(b.getCustomerId(), amount, b.getBookingCode(), key, reason);
        b.setRefundSeq(b.getRefundSeq() + 1);
    }

    public BigDecimal walletBalance(String customerId) {
        return ctx.db.read(() -> ctx.db.customers.find(customerId).map(Customer::getWalletBalance).orElse(BigDecimal.ZERO));
    }
    public List<FinancialTransaction> walletHistory(String customerId) {
        return ctx.db.read(() -> ctx.db.ledger.findWhere(t -> (t.type() == TransactionType.WALLET_CREDIT || t.type() == TransactionType.WALLET_DEBIT)
                && t.bookingCode() != null && ctx.db.bookings.find(t.bookingCode()).map(b -> customerId.equals(b.getCustomerId())).orElse(false))
                .stream().sorted(java.util.Comparator.comparing(FinancialTransaction::timestamp).reversed()).toList());
    }

    // ------------------------------------------------------------------
    private static void validate(PaymentDetails d) {
        if ("WALLET".equals(d.method())) return;
        if ("IRIS".equals(d.method())) {
            if (d.irisMobile() == null || !d.irisMobile().replaceAll("\\s", "").matches("69\\d{8}"))
                throw new BusinessException("Για IRIS απαιτείται έγκυρο κινητό (69xxxxxxxx)");
            return;
        }
        if (d.savedToken() != null) return;
        if (!d.pan().matches("\\d{13,19}")) throw new BusinessException("Μη έγκυρος αριθμός κάρτας");
        try {
            int m = d.expMonth();
            if (m < 1 || m > 12) throw new BusinessException("Μη έγκυρος μήνας λήξης");
            d.expYear();
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Η λήξη κάρτας πρέπει να είναι ΜΜ/ΕΕ");
        }
        if (d.cvv() == null || !d.cvv().matches("\\d{3,4}")) throw new BusinessException("Το CVC πρέπει να έχει 3 ή 4 ψηφία");
    }
    private Booking load(String code) { return ctx.db.bookings.find(code).orElseThrow(() -> new BusinessException("Άγνωστη κράτηση")); }
    private Booking own(String customerId, String code) {
        Booking b = load(code);
        if (customerId != null && !customerId.equals(b.getCustomerId())) throw new BusinessException("Η κράτηση δεν ανήκει στον λογαριασμό σας");
        return b;
    }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
