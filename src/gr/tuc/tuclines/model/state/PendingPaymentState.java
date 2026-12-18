package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Booking;
import gr.tuc.tuclines.model.BookingStatus;

/** Προσωρινή δέσμευση (15' για πελάτες, έως 24ω για πρακτορεία). */
public final class PendingPaymentState extends BookingState {
    public static final PendingPaymentState INSTANCE = new PendingPaymentState();
    private PendingPaymentState() { }
    @Override public BookingStatus status() { return BookingStatus.PENDING_PAYMENT; }
    @Override public void confirmPayment(Booking b) { b.changeState(ConfirmedState.INSTANCE); }
    @Override public void expire(Booking b) { b.changeState(ExpiredState.INSTANCE); }
    @Override public void cancel(Booking b) { b.changeState(CancelledBookingState.INSTANCE); }
    @Override public boolean isCancellable() { return true; }
    @Override public boolean isActive() { return true; }
}
