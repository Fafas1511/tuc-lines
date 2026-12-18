package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Booking;
import gr.tuc.tuclines.model.BookingStatus;

public final class ConfirmedState extends BookingState {
    public static final ConfirmedState INSTANCE = new ConfirmedState();
    private ConfirmedState() { }
    @Override public BookingStatus status() { return BookingStatus.CONFIRMED; }
    @Override public void checkIn(Booking b) { b.changeState(CheckedInState.INSTANCE); }
    @Override public void cancel(Booking b) { b.changeState(CancelledBookingState.INSTANCE); }
    @Override public void markNoShow(Booking b) { b.changeState(NoShowState.INSTANCE); }
    @Override public boolean isCancellable() { return true; }
    @Override public boolean isActive() { return true; }
}
