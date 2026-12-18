package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.BookingStatus;

public final class CancelledBookingState extends BookingState {
    public static final CancelledBookingState INSTANCE = new CancelledBookingState();
    private CancelledBookingState() { }
    @Override public BookingStatus status() { return BookingStatus.CANCELLED; }
}
