package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.TripStatus;

import java.time.LocalDateTime;

/** Κανονικό check-in κλειστό (30' πριν). Μόνο κρατήσεις που έγιναν μετά το κλείσιμο κάνουν check-in στον καταπέλτη (FR-BK-19). */
public final class CheckInClosedState extends TripState {
    public static final CheckInClosedState INSTANCE = new CheckInClosedState();
    private CheckInClosedState() { }
    @Override public TripStatus status() { return TripStatus.CHECK_IN_CLOSED; }
    @Override public void applyWeatherDelay(Trip trip, int m) { doDelay(trip, m); }
    @Override public void cancelTrip(Trip trip, String reason) { doCancel(trip, reason); }
    @Override public void depart(Trip trip) { trip.changeState(DepartedState.INSTANCE); }
    @Override public boolean canSell(Trip trip, LocalDateTime now, int close) { return beforeSalesClose(trip, now, close); }
}
