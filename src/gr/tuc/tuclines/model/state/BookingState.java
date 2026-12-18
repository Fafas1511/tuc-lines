package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Booking;
import gr.tuc.tuclines.model.BookingStatus;

/** [PATTERN: State – State] Αφηρημένη κατάσταση κράτησης (Σχήμα 9). Υποκλάσεις χωρίς γνωρίσματα, κοινά στιγμιότυπα. */
public abstract class BookingState {
    public abstract BookingStatus status();
    public void confirmPayment(Booking b) { illegal("επιβεβαίωση πληρωμής"); }
    public void expire(Booking b) { illegal("λήξη"); }
    public void checkIn(Booking b) { illegal("check-in"); }
    public void cancel(Booking b) { illegal("ακύρωση"); }
    public void markNoShow(Booking b) { illegal("no-show"); }
    public void complete(Booking b) { illegal("ολοκλήρωση"); }
    public boolean isCancellable() { return false; }
    /** Δεσμεύει απόθεμα. */
    public boolean isActive() { return false; }
    protected void illegal(String what) {
        throw new IllegalStateException("Μη επιτρεπτή ενέργεια: " + what + " σε κράτηση σε κατάσταση " + status());
    }
    @Override public String toString() { return status().name(); }
}
