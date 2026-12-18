package gr.tuc.tuclines.service;

import gr.tuc.tuclines.model.FinancialTransaction;
import gr.tuc.tuclines.model.TransactionType;

import java.math.BigDecimal;
import java.util.List;

/** Καταγραφή οικονομικών κινήσεων στο καθολικό (FR-SV-01/02). Μόνο προσθήκες· διόρθωση με αντιλογισμό. */
public class LedgerService {
    private final ServiceContext ctx;
    public LedgerService(ServiceContext ctx) { this.ctx = ctx; }

    public FinancialTransaction record(TransactionType type, String method, BigDecimal amount, String bookingCode,
                                       String agencyCode, String bankRef, String reason) {
        FinancialTransaction t = new FinancialTransaction(ctx.newId("TX"), ctx.now(), type, method, ServiceContext.money(amount),
                bookingCode, agencyCode, bankRef, reason, null);
        ctx.db.ledger.save(t);
        return t;
    }
    /** Αντιλογισμός: νέα εγγραφή με αντίθετο πρόσημο που δείχνει στην αρχική (η αρχική μένει ανέγγιχτη). */
    public FinancialTransaction reverse(String transactionId, String reason) {
        FinancialTransaction o = ctx.db.ledger.find(transactionId).orElseThrow(() -> new BusinessException("Άγνωστη κίνηση " + transactionId));
        boolean already = ctx.db.ledger.findWhere(x -> transactionId.equals(x.reversesTransactionId())).size() > 0;
        if (already) throw new BusinessException("Η κίνηση " + transactionId + " έχει ήδη αντιλογιστεί");
        FinancialTransaction r = new FinancialTransaction(ctx.newId("TX"), ctx.now(), TransactionType.REVERSAL, o.paymentMethod(),
                o.amount().negate(), o.bookingCode(), o.agencyCode(), o.bankReferenceCode(), reason, o.transactionId());
        ctx.db.ledger.save(r);
        return r;
    }
    public List<FinancialTransaction> forBooking(String code) { return ctx.db.ledger.findWhere(t -> code.equals(t.bookingCode())); }
}
