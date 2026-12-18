package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.TripStatus;

import java.time.LocalDateTime;

/**
 * [PATTERN: State – State] Αφηρημένη κατάσταση δρομολογίου (Σχήμα 10). Οι υποκλάσεις δεν έχουν γνωρίσματα,
 * οπότε ένα μοναδικό στιγμιότυπο (INSTANCE) κάθε κατάστασης μοιράζεται από όλα τα Trip.
 * Η προεπιλογή κάθε μετάβασης είναι «μη επιτρεπτή»· κάθε κατάσταση υπερκαλύπτει μόνο ό,τι επιτρέπει.
 */
public abstract class TripState {
    public abstract TripStatus status();

    public void openCheckIn(Trip trip) { illegal("άνοιγμα check-in"); }
    public void closeCheckIn(Trip trip) { illegal("κλείσιμο check-in"); }
    public void applyWeatherDelay(Trip trip, int totalMinutes) { illegal("καθυστέρηση"); }
    public void cancelTrip(Trip trip, String reason) { illegal("ακύρωση"); }
    public void depart(Trip trip) { illegal("αναχώρηση"); }
    public void complete(Trip trip) { illegal("ολοκλήρωση"); }
    /** Πωλήσεις ανοιχτές έως N λεπτά πριν την (πραγματική) αναχώρηση (BR-03). */
    public boolean canSell(Trip trip, LocalDateTime now, int closeSalesMinutes) { return false; }
    public boolean canCheckIn(Trip trip) { return false; }

    protected void illegal(String what) {
        throw new IllegalStateException("Μη επιτρεπτή μετάβαση: " + what + " σε δρομολόγιο σε κατάσταση " + status());
    }
    /** Κοινή λογική για τις καταστάσεις πριν την αναχώρηση. */
    protected static boolean beforeSalesClose(Trip trip, LocalDateTime now, int closeSalesMinutes) {
        return now.isBefore(trip.effectiveDeparture().minusMinutes(closeSalesMinutes));
    }
    protected static void doCancel(Trip trip, String reason) {
        trip.setCancelReason(reason);
        trip.changeState(CancelledTripState.INSTANCE);
    }
    protected static void doDelay(Trip trip, int totalMinutes) {
        if (totalMinutes < trip.getDelayMinutes()) throw new IllegalStateException("Η καθυστέρηση δεν μπορεί να μειωθεί");
        trip.setDelayMinutes(totalMinutes);
        trip.changeState(DelayedState.INSTANCE);
    }
    @Override public String toString() { return status().name(); }
}
