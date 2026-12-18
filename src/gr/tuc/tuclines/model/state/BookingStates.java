package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.BookingStatus;

public final class BookingStates {
    private BookingStates() { }
    public static BookingState of(BookingStatus s) {
        return switch (s) {
            case PENDING_PAYMENT -> PendingPaymentState.INSTANCE;
            case CONFIRMED -> ConfirmedState.INSTANCE;
            case CHECKED_IN -> CheckedInState.INSTANCE;
            case COMPLETED -> CompletedBookingState.INSTANCE;
            case CANCELLED -> CancelledBookingState.INSTANCE;
            case EXPIRED -> ExpiredState.INSTANCE;
            case NO_SHOW -> NoShowState.INSTANCE;
        };
    }
}
