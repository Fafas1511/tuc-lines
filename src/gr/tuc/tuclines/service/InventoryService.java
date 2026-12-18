package gr.tuc.tuclines.service;

import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.model.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Κοινό απόθεμα θέσεων/καμπινών/γκαράζ (BR-03, ΜΛΑ-01). Καλείται ΠΑΝΤΑ μέσα σε DataStore.tx, οπότε ο έλεγχος
 * διαθεσιμότητας και η δέσμευση είναι ατομικά – καμία θέση δεν πωλείται δύο φορές και δεν γίνεται overbooking.
 * Για τα πρακτορεία εξαιρείται επιπλέον το «όριο ασφαλείας λιμένα» (FR-BK-20).
 */
public class InventoryService {

    /** Έλεγχος διαθεσιμότητας χωρίς δέσμευση· επιστρέφει λόγο απόρριψης ή null. */
    public String checkAvailability(Trip trip, Map<AccommodationType, Integer> places, Map<VehicleCategory, Integer> vehicles, boolean agency) {
        int margin = agency ? CompanyConfig.getInstance().getPortSafetyMarginPercent() : 0;
        for (var e : places.entrySet()) {
            int reserve = (int) Math.ceil(trip.capacity(e.getKey()) * margin / 100.0);
            if (trip.available(e.getKey()) - reserve < e.getValue())
                return "Δεν υπάρχει διαθεσιμότητα για " + e.getValue() + " × " + e.getKey().label
                        + " (διαθέσιμα: " + Math.max(0, trip.available(e.getKey()) - reserve) + (agency && reserve > 0 ? ", μετά το όριο ασφαλείας λιμένα" : "") + ")";
        }
        for (var e : vehicles.entrySet()) {
            int reserve = (int) Math.ceil(trip.capacity(e.getKey()) * margin / 100.0);
            if (trip.available(e.getKey()) - reserve < e.getValue())
                return "Δεν υπάρχει χώρος γκαράζ για " + e.getValue() + " × " + e.getKey().label
                        + " (διαθέσιμα: " + Math.max(0, trip.available(e.getKey()) - reserve) + ")";
        }
        return null;
    }

    /**
     * Δεσμεύει απόθεμα για όλα τα εισιτήρια της κράτησης και αναθέτει αριθμούς θέσεων/καμπινών (FR-BK-11):
     * συνταξιδιώτες σε γειτονικές αριθμημένες θέσεις (FR-BK-12), επιβάτες με αμαξίδιο κοντά στον ανελκυστήρα (FR-BK-13).
     */
    public void allocate(Trip trip, Booking b, boolean agency) {
        Map<AccommodationType, Integer> need = new EnumMap<>(AccommodationType.class);
        Map<VehicleCategory, Integer> veh = new EnumMap<>(VehicleCategory.class);
        // Καμπίνες: ομαδοποίηση επιβατών ανά καμπίνα (cabinNo από πρακτορείο ή διαδοχικό γέμισμα για το site)
        Map<String, List<PassengerTicket>> cabinGroups = groupCabins(b);
        for (PassengerTicket p : b.activePassengers()) {
            if (p.isInfantWithoutSeat() || p.getAccommodation().isCabin()) continue;
            need.merge(p.getAccommodation(), 1, Integer::sum);
        }
        for (var g : cabinGroups.entrySet()) need.merge(g.getValue().get(0).getAccommodation(), 1, Integer::sum);
        for (VehicleTicket v : b.activeVehicles()) veh.merge(v.getCategory(), 1, Integer::sum);
        String why = checkAvailability(trip, need, veh, agency);
        if (why != null) throw new BusinessException(why);

        String code = b.getBookingCode();
        // Κατάστρωμα
        int deck = need.getOrDefault(AccommodationType.DECK, 0);
        trip.takeDeck(deck);
        for (PassengerTicket p : b.activePassengers())
            if (!p.isInfantWithoutSeat() && p.getAccommodation() == AccommodationType.DECK) p.setSeatOrCabinNumber(null);
        // Αριθμημένες θέσεις
        List<PassengerTicket> seated = b.activePassengers().stream()
                .filter(p -> !p.isInfantWithoutSeat() && p.getAccommodation() == AccommodationType.NUMBERED_SEAT).toList();
        assignSeats(trip, seated, code);
        // Καμπίνες
        for (List<PassengerTicket> group : cabinGroups.values()) {
            AccommodationType type = group.get(0).getAccommodation();
            boolean wheelchair = group.stream().anyMatch(PassengerTicket::isRequiresWheelchair);
            List<SeatUnit> free = new ArrayList<>(trip.freeUnits(type));
            free.sort(Comparator.comparing((SeatUnit u) -> wheelchair != u.nearElevator()).thenComparing(SeatUnit::number));
            SeatUnit cabin = free.get(0);
            trip.occupyUnit(cabin.number(), code);
            for (int i = 0; i < group.size(); i++) {
                group.get(i).setSeatOrCabinNumber(cabin.number());
                group.get(i).setWholeCabin(i == 0);
            }
        }
        // Κρεβάτια σε κοινές 4κλινες καμπίνες ίδιου φύλου (FR-ADM-07)
        for (PassengerTicket p : b.activePassengers())
            if (!p.isInfantWithoutSeat() && p.getAccommodation() == AccommodationType.CABIN_4BED_BED) assignBed(trip, p, code);
        // Βρέφη χωρίς θέση κάθονται με τον συνοδό – δεν δεσμεύουν απόθεμα
        for (VehicleTicket v : b.activeVehicles()) trip.takeVehicle(v.getCategory());
    }

    /**
     * Κρεβάτι για τον επιβάτη: πρώτα σε ήδη κοινή καμπίνα ίδιου φύλου με ελεύθερο κρεβάτι, αλλιώς ανοίγει νέα 4κλινη ως
     * κοινή (το εισιτήριο που την άνοιξε σημειώνεται, ώστε να δηλωθεί στο Agency Service ως μία καμπίνα CABIN_4).
     */
    private void assignBed(Trip trip, PassengerTicket p, String code) {
        String g = p.getGender();
        SeatUnit cabin = trip.getUnits().stream()
                .filter(u -> u.type() == AccommodationType.CABIN_4BED && g.equals(trip.sharedGender(u.number())) && trip.bedsTaken(u.number()) < 4)
                .sorted(Comparator.comparing((SeatUnit u) -> -trip.bedsTaken(u.number())).thenComparing(SeatUnit::number)).findFirst().orElse(null);
        if (cabin == null) {
            List<SeatUnit> free = new ArrayList<>(trip.freeUnits(AccommodationType.CABIN_4BED));
            if (free.isEmpty()) throw new BusinessException("Δεν υπάρχει διαθέσιμο κρεβάτι σε 4κλινη για " + ("F".equals(g) ? "γυναίκες" : "άνδρες"));
            free.sort(Comparator.comparing((SeatUnit u) -> p.isRequiresWheelchair() != u.nearElevator()).thenComparing(SeatUnit::number));
            cabin = free.get(0);
            trip.occupyUnit(cabin.number(), Trip.SHARED + g);
            p.setWholeCabin(true);
        }
        for (int bed = 1; bed <= 4; bed++) {
            String key = cabin.number() + "/" + bed;
            if (!trip.getOccupiedUnits().containsKey(key)) {
                trip.occupyUnit(key, code);
                p.setSeatOrCabinNumber(key);
                return;
            }
        }
    }

    private Map<String, List<PassengerTicket>> groupCabins(Booking b) {
        Map<String, List<PassengerTicket>> groups = new LinkedHashMap<>();
        Map<AccommodationType, Integer> fill = new EnumMap<>(AccommodationType.class);
        Map<AccommodationType, Integer> counter = new EnumMap<>(AccommodationType.class);
        for (PassengerTicket p : b.activePassengers()) {
            if (p.isInfantWithoutSeat() || !p.getAccommodation().isCabin()) continue;
            AccommodationType t = p.getAccommodation();
            String key;
            if (p.getAccommodationIndex() != null && p.getCabinNo() != null) {
                key = t + "#" + p.getAccommodationIndex() + "/" + p.getCabinNo();
            } else {
                int f = fill.getOrDefault(t, 0);
                if (f == 0) counter.merge(t, 1, Integer::sum);
                key = t + "#site/" + counter.get(t);
                fill.put(t, (f + 1) % t.beds);
            }
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
        }
        return groups;
    }

    private void assignSeats(Trip trip, List<PassengerTicket> seated, String code) {
        if (seated.isEmpty()) return;
        List<SeatUnit> free = new ArrayList<>(trip.freeUnits(AccommodationType.NUMBERED_SEAT));
        free.sort(Comparator.comparing(SeatUnit::number));
        List<PassengerTicket> wheel = seated.stream().filter(PassengerTicket::isRequiresWheelchair).toList();
        List<PassengerTicket> others = seated.stream().filter(p -> !p.isRequiresWheelchair()).toList();
        for (PassengerTicket p : wheel) {
            SeatUnit u = free.stream().filter(SeatUnit::nearElevator).findFirst().orElse(free.get(0));
            free.remove(u);
            trip.occupyUnit(u.number(), code);
            p.setSeatOrCabinNumber(u.number());
        }
        // Αναζήτηση συνεχόμενου μπλοκ αριθμών μήκους k
        int k = others.size();
        int start = -1;
        for (int i = 0; i + k <= free.size() && k > 0; i++) {
            boolean ok = true;
            for (int j = 1; j < k && ok; j++) ok = num(free.get(i + j)) == num(free.get(i)) + j;
            if (ok) { start = i; break; }
        }
        List<SeatUnit> chosen = start >= 0 ? new ArrayList<>(free.subList(start, start + k)) : new ArrayList<>(free.subList(0, k));
        for (int i = 0; i < k; i++) {
            trip.occupyUnit(chosen.get(i).number(), code);
            others.get(i).setSeatOrCabinNumber(chosen.get(i).number());
        }
    }
    private static int num(SeatUnit u) {
        try { return Integer.parseInt(u.number()); } catch (NumberFormatException e) { return -1000; }
    }

    /** Αποδέσμευση του αποθέματος ενός εισιτηρίου (ακύρωση, λήξη). */
    public void release(Trip trip, Ticket t) {
        if (t instanceof VehicleTicket v) { trip.releaseVehicle(v.getCategory()); return; }
        PassengerTicket p = (PassengerTicket) t;
        if (p.isInfantWithoutSeat() || p.getAccommodation() == null) return;
        switch (p.getAccommodation()) {
            case DECK -> trip.releaseDeck(1);
            case NUMBERED_SEAT -> { if (p.getSeatOrCabinNumber() != null) trip.releaseUnit(p.getSeatOrCabinNumber()); }
            case CABIN_4BED_BED -> {
                String bed = p.getSeatOrCabinNumber();
                if (bed == null) return;
                trip.releaseUnit(bed);
                String cabin = bed.substring(0, bed.indexOf('/'));
                if (trip.bedsTaken(cabin) == 0) trip.releaseUnit(cabin);   // άδειασε: ξανά διαθέσιμη ως ολόκληρη καμπίνα
            }
            default -> { if (p.isWholeCabin() && p.getSeatOrCabinNumber() != null) trip.releaseUnit(p.getSeatOrCabinNumber()); }
        }
    }
    public void releaseAll(Trip trip, Booking b) {
        for (Ticket t : b.allTickets()) if (t.isActive()) release(trip, t);
    }
}
