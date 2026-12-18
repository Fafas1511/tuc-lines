package gr.tuc.tuclines.service.policy;

import gr.tuc.tuclines.model.Trip;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/** Εναλλακτική (π.χ. προωθητική περίοδος): 100% έως 48ω πριν, 50% έως 6ω πριν, μετά 0%. */
public class FlexibleRefundPolicy implements RefundPolicy {
    @Override public Refund evaluate(Trip trip, LocalDateTime now, int freeDelay) {
        if (trip.getDelayMinutes() > freeDelay) return new Refund(BigDecimal.ONE, true, "Καθυστέρηση > " + freeDelay + "': 100%");
        Duration left = Duration.between(now, trip.getDepartureDateTime());
        if (left.compareTo(Duration.ofHours(48)) >= 0) return new Refund(BigDecimal.ONE, false, "Έως 48 ώρες πριν: 100% του ναύλου");
        if (left.compareTo(Duration.ofHours(6)) >= 0) return new Refund(new BigDecimal("0.50"), false, "48 – 6 ώρες πριν: 50% του ναύλου");
        return new Refund(BigDecimal.ZERO, false, "Λιγότερο από 6 ώρες πριν: καμία επιστροφή");
    }
    @Override public String name() { return "FLEXIBLE"; }
}
