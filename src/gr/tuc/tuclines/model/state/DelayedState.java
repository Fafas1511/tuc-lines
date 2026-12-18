package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.TripStatus;

import java.time.LocalDateTime;

/** Καθυστέρηση λόγω καιρού. Οι χρόνοι check-in/πωλήσεων μετατίθενται με βάση την effectiveDeparture. */
public final class DelayedState extends TripState {
    public static final DelayedState INSTANCE = new DelayedState();
    private DelayedState() { }
    @Override public TripStatus status() { return TripStatus.DELAYED; }
    @Override public void openCheckIn(Trip trip) { /* παραμένει DELAYED· το check-in επιτρέπεται ήδη */ }
    @Override public void closeCheckIn(Trip trip) { /* παραμένει DELAYED */ }
    @Override public void applyWeatherDelay(Trip trip, int m) { doDelay(trip, m); }
    @Override public void cancelTrip(Trip trip, String reason) { doCancel(trip, reason); }
    @Override public void depart(Trip trip) { trip.changeState(DepartedState.INSTANCE); }
    @Override public boolean canSell(Trip trip, LocalDateTime now, int close) { return beforeSalesClose(trip, now, close); }
    @Override public boolean canCheckIn(Trip trip) { return true; }
}
