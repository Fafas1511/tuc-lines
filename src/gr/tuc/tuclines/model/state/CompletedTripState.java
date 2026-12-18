package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.TripStatus;

/** Τελική κατάσταση (CompletedState του Σχήματος 10). */
public final class CompletedTripState extends TripState {
    public static final CompletedTripState INSTANCE = new CompletedTripState();
    private CompletedTripState() { }
    @Override public TripStatus status() { return TripStatus.COMPLETED; }
}
