package gr.tuc.tuclines.event;

import java.util.Map;

/** Γεγονός του πεδίου που δημοσιεύεται στο {@link EventBus}. */
public record DomainEvent(Type type, String tripId, String bookingCode, String message, Map<String, Object> data) {
    public enum Type {
        BOOKING_CONFIRMED, BOOKING_CANCELLED, BOOKING_EXPIRED, BOOKING_CHECKED_IN,
        TRIP_CHECKIN_OPENED, TRIP_CHECKIN_CLOSED, TRIP_DELAYED, TRIP_CANCELLED, TRIP_DEPARTED, TRIP_COMPLETED, TRIP_CHANGED,
        AGENCY_REQUEST_PROCESSED, ADMIN_ALERT, DATA_CHANGED, SIMULATION_LOG
    }
    public static DomainEvent of(Type t, String tripId, String bookingCode, String message) {
        return new DomainEvent(t, tripId, bookingCode, message, Map.of());
    }
    public Object get(String k) { return data == null ? null : data.get(k); }
}
