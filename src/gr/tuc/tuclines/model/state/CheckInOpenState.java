package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.TripStatus;

import java.time.LocalDateTime;

public final class CheckInOpenState extends TripState {
    public static final CheckInOpenState INSTANCE = new CheckInOpenState();
    private CheckInOpenState() { }
    @Override public TripStatus status() { return TripStatus.CHECK_IN_OPEN; }
    @Override public void closeCheckIn(Trip trip) { trip.changeState(CheckInClosedState.INSTANCE); }
    @Override public void applyWeatherDelay(Trip trip, int m) { doDelay(trip, m); }
    @Override public void cancelTrip(Trip trip, String reason) { doCancel(trip, reason); }
    @Override public void depart(Trip trip) { trip.changeState(DepartedState.INSTANCE); }
    @Override public boolean canSell(Trip trip, LocalDateTime now, int close) { return beforeSalesClose(trip, now, close); }
    @Override public boolean canCheckIn(Trip trip) { return true; }
}
