package gr.tuc.tuclines.model;

import gr.tuc.tuclines.model.state.TripState;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * «entity» Δρομολόγιο: αντίγραφο ενός ScheduleTemplate για συγκεκριμένη ημερομηνία.
 *
 * [PATTERN: State – Context] Η συμπεριφορά (επιτρεπτές μεταβάσεις, πώληση, check-in) ανατίθεται στο currentState.
 * [PATTERN: Prototype] Το {@link #copy()} κλωνοποιεί ένα πρωτότυπο δρομολόγιο του προτύπου, ώστε η μαζική
 * παραγωγή αντιγράφων (FR-ADM-03) να αλλάζει μόνο ημερομηνία/αναγνωριστικό.
 */
public class Trip implements Cloneable {
    private String tripId, templateId, routeId, fromPort, toPort, shipCode, cancelReason;
    private LocalDateTime departureDateTime, arrivalDateTime;
    private TripState currentState = gr.tuc.tuclines.model.state.ScheduledState.INSTANCE;
    private int delayMinutes;
    private boolean checkInReminderSent, freeCancellationNotified;

    // --- Απόθεμα (κοινό για site και πρακτορεία, BR-03) ---
    private int deckCapacity, deckUsed;
    private Map<VehicleCategory, Integer> vehicleCapacity = new EnumMap<>(VehicleCategory.class);
    private Map<VehicleCategory, Integer> vehicleUsed = new EnumMap<>(VehicleCategory.class);
    private List<SeatUnit> units = new ArrayList<>();
    /** Κατειλημμένες μονάδες (θέση ή καμπίνα) → κωδικός κράτησης. */
    private Map<String, String> occupiedUnits = new LinkedHashMap<>();

    // ------------------------------------------------------------------ State
    public TripState getCurrentState() { return currentState; }
    public TripStatus getStatus() { return currentState.status(); }
    public void changeState(TripState s) { currentState = s; }
    public void openCheckIn() { currentState.openCheckIn(this); }
    public void closeCheckIn() { currentState.closeCheckIn(this); }
    public void applyWeatherDelay(int totalMinutes) { currentState.applyWeatherDelay(this, totalMinutes); }
    public void cancelTrip(String reason) { currentState.cancelTrip(this, reason); }
    public void depart() { currentState.depart(this); }
    public void complete() { currentState.complete(this); }
    public boolean canSell(LocalDateTime now, int closeSalesMinutes) { return currentState.canSell(this, now, closeSalesMinutes); }
    public boolean canCheckIn() { return currentState.canCheckIn(this); }

    /** Πραγματική αναχώρηση/άφιξη μετά από τυχόν καθυστέρηση. */
    public LocalDateTime effectiveDeparture() { return departureDateTime.plusMinutes(delayMinutes); }
    public LocalDateTime effectiveArrival() { return arrivalDateTime.plusMinutes(delayMinutes); }

    // ------------------------------------------------------------------ Prototype
    public Trip copy() {
        try {
            Trip t = (Trip) super.clone();
            t.vehicleCapacity = new EnumMap<>(VehicleCategory.class);
            t.vehicleCapacity.putAll(vehicleCapacity);
            t.vehicleUsed = new EnumMap<>(VehicleCategory.class);
            t.vehicleUsed.putAll(vehicleUsed);
            t.units = new ArrayList<>(units);
            t.occupiedUnits = new LinkedHashMap<>(occupiedUnits);
            return t;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    // ------------------------------------------------------------------ Απόθεμα
    public void applyShipCapacity(Ship ship) {
        shipCode = ship.getShipCode();
        deckCapacity = ship.getDeckCapacity();
        for (VehicleCategory c : VehicleCategory.values()) vehicleCapacity.put(c, ship.vehicleCapacity(c));
        units = new ArrayList<>(ship.getUnits());
    }
    public int available(AccommodationType t) {
        return switch (t) {
            case DECK -> deckCapacity - deckUsed;
            default -> (int) units.stream().filter(u -> u.type() == t && !occupiedUnits.containsKey(u.number())).count();
        };
    }
    public int capacity(AccommodationType t) {
        return t == AccommodationType.DECK ? deckCapacity : (int) units.stream().filter(u -> u.type() == t).count();
    }
    public int available(VehicleCategory c) { return vehicleCapacity.getOrDefault(c, 0) - vehicleUsed.getOrDefault(c, 0); }
    public int capacity(VehicleCategory c) { return vehicleCapacity.getOrDefault(c, 0); }
    public int used(VehicleCategory c) { return vehicleUsed.getOrDefault(c, 0); }

    public List<SeatUnit> freeUnits(AccommodationType t) {
        List<SeatUnit> r = new ArrayList<>();
        for (SeatUnit u : units) if (u.type() == t && !occupiedUnits.containsKey(u.number())) r.add(u);
        return r;
    }
    public void occupyUnit(String unit, String bookingCode) {
        if (occupiedUnits.containsKey(unit)) throw new IllegalStateException("Η μονάδα " + unit + " είναι ήδη κατειλημμένη");
        occupiedUnits.put(unit, bookingCode);
    }
    public void releaseUnit(String unit) { occupiedUnits.remove(unit); }
    public void takeDeck(int n) {
        if (deckUsed + n > deckCapacity) throw new IllegalStateException("Δεν υπάρχουν θέσεις καταστρώματος");
        deckUsed += n;
    }
    public void releaseDeck(int n) { deckUsed = Math.max(0, deckUsed - n); }
    public void takeVehicle(VehicleCategory c) {
        if (available(c) <= 0) throw new IllegalStateException("Δεν υπάρχει χώρος γκαράζ για " + c.label);
        vehicleUsed.merge(c, 1, Integer::sum);
    }
    public void releaseVehicle(VehicleCategory c) { vehicleUsed.merge(c, -1, (a, b) -> Math.max(0, a + b)); }

    // ------------------------------------------------------------------ getters/setters
    public String getTripId() { return tripId; }
    public void setTripId(String id) { tripId = id; }
    public String getTemplateId() { return templateId; }
    public void setTemplateId(String t) { templateId = t; }
    public String getRouteId() { return routeId; }
    public void setRouteId(String r) { routeId = r; }
    public String getFromPort() { return fromPort; }
    public void setFromPort(String p) { fromPort = p; }
    public String getToPort() { return toPort; }
    public void setToPort(String p) { toPort = p; }
    public String getShipCode() { return shipCode; }
    public void setShipCode(String s) { shipCode = s; }
    public String getCancelReason() { return cancelReason; }
    public void setCancelReason(String r) { cancelReason = r; }
    public LocalDateTime getDepartureDateTime() { return departureDateTime; }
    public void setDepartureDateTime(LocalDateTime d) { departureDateTime = d; }
    public LocalDateTime getArrivalDateTime() { return arrivalDateTime; }
    public void setArrivalDateTime(LocalDateTime a) { arrivalDateTime = a; }
    public int getDelayMinutes() { return delayMinutes; }
    public void setDelayMinutes(int m) { delayMinutes = m; }
    public boolean isCheckInReminderSent() { return checkInReminderSent; }
    public void setCheckInReminderSent(boolean s) { checkInReminderSent = s; }
    public boolean isFreeCancellationNotified() { return freeCancellationNotified; }
    public void setFreeCancellationNotified(boolean s) { freeCancellationNotified = s; }
    public int getDeckCapacity() { return deckCapacity; }
    public void setDeckCapacity(int c) { deckCapacity = c; }
    public int getDeckUsed() { return deckUsed; }
    public void setDeckUsed(int u) { deckUsed = u; }
    public Map<VehicleCategory, Integer> getVehicleCapacity() { return vehicleCapacity; }
    public Map<VehicleCategory, Integer> getVehicleUsed() { return vehicleUsed; }
    public List<SeatUnit> getUnits() { return units; }
    public Map<String, String> getOccupiedUnits() { return occupiedUnits; }

    @Override public String toString() { return tripId + " " + fromPort + "→" + toPort + " " + departureDateTime; }
}
