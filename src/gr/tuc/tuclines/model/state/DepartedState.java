package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.TripStatus;

public final class DepartedState extends TripState {
    public static final DepartedState INSTANCE = new DepartedState();
    private DepartedState() { }
    @Override public TripStatus status() { return TripStatus.DEPARTED; }
    @Override public void complete(Trip trip) { trip.changeState(CompletedTripState.INSTANCE); }
}
