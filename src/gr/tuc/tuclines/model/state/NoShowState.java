package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.BookingStatus;

public final class NoShowState extends BookingState {
    public static final NoShowState INSTANCE = new NoShowState();
    private NoShowState() { }
    @Override public BookingStatus status() { return BookingStatus.NO_SHOW; }
}
