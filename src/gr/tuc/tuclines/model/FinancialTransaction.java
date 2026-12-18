package gr.tuc.tuclines.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * «entity» Οικονομική κίνηση του καθολικού. Αμετάβλητη (record) και ποτέ δεν διαγράφεται·
 * οι διορθώσεις γίνονται με νέα κίνηση REVERSAL που δείχνει στην αρχική (BR-12, ΜΛΑ-06).
 */
public record FinancialTransaction(String transactionId, LocalDateTime timestamp, TransactionType type, String paymentMethod,
                                   BigDecimal amount, String bookingCode, String agencyCode, String bankReferenceCode,
                                   String reason, String reversesTransactionId) { }
