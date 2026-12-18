package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.TripStatus;

import java.time.LocalDateTime;

public final class ScheduledState extends TripState {
    public static final ScheduledState INSTANCE = new ScheduledState();
    private ScheduledState() { }
    @Override public TripStatus status() { return TripStatus.SCHEDULED; }
    @Override public void openCheckIn(Trip trip) { trip.changeState(CheckInOpenState.INSTANCE); }
    @Override public void applyWeatherDelay(Trip trip, int m) { doDelay(trip, m); }
    @Override public void cancelTrip(Trip trip, String reason) { doCancel(trip, reason); }
    @Override public void depart(Trip trip) { trip.changeState(DepartedState.INSTANCE); }
    @Override public boolean canSell(Trip trip, LocalDateTime now, int close) { return beforeSalesClose(trip, now, close); }
}
