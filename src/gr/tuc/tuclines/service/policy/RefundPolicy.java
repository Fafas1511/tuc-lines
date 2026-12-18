package gr.tuc.tuclines.service.policy;

import gr.tuc.tuclines.model.Trip;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * [PATTERN: Strategy] Πολιτική επιστροφών σε ακύρωση από πελάτη/πρακτορείο (BR-07). Η εκφώνηση ζητά οι πολιτικές
 * να αλλάζουν χωρίς τροποποίηση του υπόλοιπου συστήματος: ο CancellationController εξαρτάται μόνο από αυτή τη διεπαφή.
 */
public interface RefundPolicy {
    record Refund(BigDecimal fareRate, boolean serviceFeeRefunded, String explanation) { }
    Refund evaluate(Trip trip, LocalDateTime now, int freeCancellationDelayMinutes);
    String name();
}
