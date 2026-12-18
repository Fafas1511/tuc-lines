package gr.tuc.tuclines.service;

import gr.tuc.tuclines.integration.IPaymentGateway;
import gr.tuc.tuclines.integration.PaymentDetails;
import gr.tuc.tuclines.integration.PaymentResult;
import gr.tuc.tuclines.model.*;

import java.math.BigDecimal;

/**
 * Ηλεκτρονικό πορτοφόλι πελάτη (FR-CANC-07) ως ακόμη ένας «πάροχος πληρωμών».
 * [PATTERN: Factory Method – ConcreteProduct] Καταχωρείται στην PaymentAdapterFactory με register("WALLET", …):
 * ο PaymentController πληρώνει, ελέγχει και επιστρέφει χρήματα ακριβώς όπως με PelagosPay/ErmisGate, χωρίς καμία
 * αλλαγή στον κώδικά του – απόδειξη ότι νέα μέθοδος πληρωμής = νέα κλάση + μία εγγραφή.
 *
 * Κάθε κίνηση γίνεται ατομικά (DataStore.tx) και είναι ασφαλής σε επανάληψη: το κλειδί της κίνησης αποθηκεύεται στο
 * καθολικό (bankReferenceCode) και ίδιο κλειδί επιστρέφει την ίδια κίνηση.
 */
public class WalletPaymentGateway implements IPaymentGateway {
    public static final String NAME = "WALLET";
    private final ServiceContext ctx;
    private final LedgerService ledger;

    public WalletPaymentGateway(ServiceContext ctx) {
        this.ctx = ctx;
        this.ledger = new LedgerService(ctx);
    }

    @Override public String name() { return NAME; }
    @Override public boolean supports(String method) { return "WALLET".equals(method); }

    @Override public PaymentResult charge(BigDecimal amount, PaymentDetails d, String bookingCode, String key, String description) {
        return ctx.db.tx(() -> {
            if (existing(TransactionType.WALLET_DEBIT, key)) return ok(key);
            Booking b = ctx.db.bookings.find(bookingCode).orElse(null);
            Customer c = b == null ? null : ctx.db.customers.find(b.getCustomerId()).orElse(null);
            if (c == null) return PaymentResult.declined(NAME, null, "no_wallet", "Το πορτοφόλι δεν βρέθηκε");
            if (c.getWalletBalance().compareTo(amount) < 0)
                return PaymentResult.declined(NAME, null, "insufficient_wallet", "Ανεπαρκές υπόλοιπο πορτοφολιού (" + ServiceContext.eur(c.getWalletBalance()) + ")");
            c.setWalletBalance(c.getWalletBalance().subtract(amount));
            ctx.db.customers.save(c);
            ledger.record(TransactionType.WALLET_DEBIT, NAME, amount, bookingCode, null, key, "Πληρωμή κράτησης " + bookingCode + " από το πορτοφόλι");
            return ok(key);
        });
    }

    @Override public PaymentResult status(String id) { return ok(id); }

    @Override public PaymentResult find(String reference, String key) {
        return ctx.db.read(() -> existing(TransactionType.WALLET_DEBIT, key) ? ok(key) : PaymentResult.declined(NAME, null, "not_found", "Δεν βρέθηκε κίνηση"));
    }

    /** Επιστροφή κράτησης που πληρώθηκε από το πορτοφόλι: πίστωση στο ίδιο πορτοφόλι. */
    @Override public PaymentResult refund(String debitKey, BigDecimal amount, String key, String reason) {
        return ctx.db.tx(() -> {
            FinancialTransaction debit = ctx.db.ledger.findWhere(t -> t.type() == TransactionType.WALLET_DEBIT && debitKey.equals(t.bankReferenceCode()))
                    .stream().findFirst().orElse(null);
            if (debit == null) return PaymentResult.declined(NAME, null, "not_found", "Άγνωστη κίνηση πορτοφολιού");
            Booking b = ctx.db.bookings.find(debit.bookingCode()).orElseThrow();
            credit(b.getCustomerId(), amount, b.getBookingCode(), key, reason);
            return ok(key);
        });
    }

    /** Πίστωση πορτοφολιού (π.χ. ο πελάτης επέλεξε επιστροφή στο πορτοφόλι αντί για την κάρτα). Ασφαλής σε επανάληψη. */
    public void credit(String customerId, BigDecimal amount, String bookingCode, String key, String reason) {
        ctx.db.tx(() -> {
            if (existing(TransactionType.WALLET_CREDIT, key)) return;
            Customer c = ctx.db.customers.find(customerId).orElseThrow(() -> new BusinessException("Άγνωστος πελάτης"));
            c.setWalletBalance(c.getWalletBalance().add(amount));
            ctx.db.customers.save(c);
            ledger.record(TransactionType.WALLET_CREDIT, NAME, amount, bookingCode, null, key, reason);
        });
    }

    private boolean existing(TransactionType type, String key) {
        return !ctx.db.ledger.findWhere(t -> t.type() == type && key.equals(t.bankReferenceCode())).isEmpty();
    }
    private static PaymentResult ok(String id) { return new PaymentResult(PaymentResult.Status.APPROVED, NAME, id, "Εγκρίθηκε", null, null, null); }
}
