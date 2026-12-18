package gr.tuc.tuclines.service.policy;

import gr.tuc.tuclines.model.Trip;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/** BR-07: >7 ημέρες 90%, 7ημ–24ω 50%, <24ω 0% επί του ναύλου· καθυστέρηση >90' → 100% μαζί με το τέλος. */
public class StandardRefundPolicy implements RefundPolicy {
    @Override public Refund evaluate(Trip trip, LocalDateTime now, int freeDelay) {
        if (trip.getDelayMinutes() > freeDelay)
            return new Refund(BigDecimal.ONE, true, "Καθυστέρηση " + trip.getDelayMinutes() + "' > " + freeDelay + "': επιστροφή 100% (ναύλος + τέλος)");
        Duration left = Duration.between(now, trip.getDepartureDateTime());
        if (left.compareTo(Duration.ofDays(7)) > 0) return new Refund(new BigDecimal("0.90"), false, "Πάνω από 7 ημέρες πριν: 90% του ναύλου");
        if (left.compareTo(Duration.ofHours(24)) >= 0) return new Refund(new BigDecimal("0.50"), false, "7 ημέρες – 24 ώρες πριν: 50% του ναύλου");
        return new Refund(BigDecimal.ZERO, false, "Λιγότερο από 24 ώρες πριν: καμία επιστροφή");
    }
    @Override public String name() { return "STANDARD"; }
}
