package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Booking;
import gr.tuc.tuclines.model.BookingStatus;

/** Όλοι οι ενεργοί επιβάτες/οχήματα έχουν κάνει check-in· δεν ακυρώνεται πλέον από τον πελάτη. */
public final class CheckedInState extends BookingState {
    public static final CheckedInState INSTANCE = new CheckedInState();
    private CheckedInState() { }
    @Override public BookingStatus status() { return BookingStatus.CHECKED_IN; }
    @Override public void checkIn(Booking b) { /* ήδη */ }
    @Override public void complete(Booking b) { b.changeState(CompletedBookingState.INSTANCE); }
    /** Ακύρωση από την εταιρεία (π.χ. καιρός) εξακολουθεί να επιτρέπεται. */
    @Override public void cancel(Booking b) { b.changeState(CancelledBookingState.INSTANCE); }
    @Override public boolean isActive() { return true; }
}
