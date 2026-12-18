package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.TripStatus;

/** Αντιστοίχιση enum → μοναδικό στιγμιότυπο κατάστασης (για την ανάκτηση από το αρχείο). */
public final class TripStates {
    private TripStates() { }
    public static TripState of(TripStatus s) {
        return switch (s) {
            case SCHEDULED -> ScheduledState.INSTANCE;
            case CHECK_IN_OPEN -> CheckInOpenState.INSTANCE;
            case CHECK_IN_CLOSED -> CheckInClosedState.INSTANCE;
            case DELAYED -> DelayedState.INSTANCE;
            case DEPARTED -> DepartedState.INSTANCE;
            case COMPLETED -> CompletedTripState.INSTANCE;
            case CANCELLED -> CancelledTripState.INSTANCE;
        };
    }
}
