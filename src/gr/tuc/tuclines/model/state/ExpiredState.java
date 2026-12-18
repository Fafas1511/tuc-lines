package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.BookingStatus;

public final class ExpiredState extends BookingState {
    public static final ExpiredState INSTANCE = new ExpiredState();
    private ExpiredState() { }
    @Override public BookingStatus status() { return BookingStatus.EXPIRED; }
}
