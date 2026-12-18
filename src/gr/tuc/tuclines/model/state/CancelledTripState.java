package gr.tuc.tuclines.model.state;

import gr.tuc.tuclines.model.TripStatus;

/** Τελική κατάσταση (CancelledState του Σχήματος 10). */
public final class CancelledTripState extends TripState {
    public static final CancelledTripState INSTANCE = new CancelledTripState();
    private CancelledTripState() { }
    @Override public TripStatus status() { return TripStatus.CANCELLED; }
}
