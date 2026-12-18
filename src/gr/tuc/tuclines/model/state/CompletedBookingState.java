package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.BookingStatus;

public final class CompletedBookingState extends BookingState {
    public static final CompletedBookingState INSTANCE = new CompletedBookingState();
    private CompletedBookingState() { }
    @Override public BookingStatus status() { return BookingStatus.COMPLETED; }
}
