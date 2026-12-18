package gr.tuc.tuclines.service;

import gr.tuc.tuclines.model.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * [PATTERN: Builder] Μια κράτηση συναρμολογείται σταδιακά (επιβάτες, θέσεις, εκπτώσεις, οχήματα, promo) από
 * τη φόρμα του UC-04/UC-05 και πρέπει να ικανοποιεί πολλούς κανόνες ΤΑΥΤΟΧΡΟΝΑ πριν υπάρξει (1–9 επιβάτες,
 * ενήλικος οδηγός ανά όχημα, δικαιολογητικά εκπτώσεων, ηλικίες βρεφών/παιδιών, συνοδός ΑμεΑ...).
 * Ο Builder συλλέγει τα στοιχεία και το {@link #build} είτε επιστρέφει πλήρη, έγκυρη Booking είτε απορρίπτει με
 * συγκεκριμένο μήνυμα – δεν υπάρχει ποτέ «μισοφτιαγμένη» κράτηση.
 */
public class BookingBuilder {
    public static final int MAX_PASSENGERS = 9;

    private final TicketFactory tickets;
    private String bookingCode;
    private Trip trip;
    private String customerId;
    private String promoCode;
    private final List<PassengerData> passengers = new ArrayList<>();
    private final List<VehicleData> vehicles = new ArrayList<>();

    public BookingBuilder(TicketFactory tickets) { this.tickets = tickets; }

    public BookingBuilder code(String c) { bookingCode = c; return this; }
    public BookingBuilder trip(Trip t) { trip = t; return this; }
    public BookingBuilder customer(String id) { customerId = id; return this; }
    public BookingBuilder promo(String code) { promoCode = code == null || code.isBlank() ? null : code.trim().toUpperCase(); return this; }
    public BookingBuilder addPassenger(PassengerData p) { passengers.add(p); return this; }
    public BookingBuilder addVehicle(VehicleData v) { vehicles.add(v); return this; }
    public List<PassengerData> passengers() { return passengers; }

    public Booking build() {
        if (trip == null || bookingCode == null) throw new IllegalStateException("Λείπει δρομολόγιο ή κωδικός");
        if (passengers.isEmpty() || passengers.size() > MAX_PASSENGERS)
            throw new BusinessException("Κάθε κράτηση έχει από 1 έως " + MAX_PASSENGERS + " επιβάτες (BR-02)");
        LocalDate dep = trip.getDepartureDateTime().toLocalDate();
        int disabled = 0, companions = 0, adults = 0;
        for (int i = 0; i < passengers.size(); i++) {
            PassengerData p = passengers.get(i);
            String who = "Επιβάτης " + (i + 1) + ": ";
            if (p.fullName() == null || p.fullName().isBlank()) throw new BusinessException(who + "λείπει το ονοματεπώνυμο");
            if (p.birthDate() == null) throw new BusinessException(who + "λείπει η ημερομηνία γέννησης");
            if (p.birthDate().isAfter(dep)) throw new BusinessException(who + "μη έγκυρη ημερομηνία γέννησης");
            int age = java.time.Period.between(p.birthDate(), dep).getYears();
            if (age >= 18) adults++;
            if (age >= 12 && (p.idOrPassport() == null || p.idOrPassport().isBlank()))
                throw new BusinessException(who + "απαιτείται αριθμός ΑΔΤ/Διαβατηρίου");
            if (p.infantWithoutSeat() && age > 4) throw new BusinessException(who + "«χωρίς θέση» επιτρέπεται μόνο για βρέφη 0–4 ετών");
            if (!p.infantWithoutSeat() && p.accommodation() == null) throw new BusinessException(who + "επιλέξτε τύπο θέσης");
            DiscountType d = p.discount() == null ? DiscountType.NONE : p.discount();
            if (d == DiscountType.INFANT_FREE && age > 4) throw new BusinessException(who + "η έκπτωση βρέφους ισχύει για 0–4 ετών");
            if (d == DiscountType.CHILD_50 && (age < 5 || age > 11)) throw new BusinessException(who + "η έκπτωση παιδιού ισχύει για 5–11 ετών");
            if (d.needsDocument && (p.discountDoc() == null || p.discountDoc().isBlank()))
                throw new BusinessException(who + "για την έκπτωση «" + d.label + "» απαιτείται αριθμός δικαιολογητικού (FR-PRIC-05)");
            if (p.accommodation() == AccommodationType.CABIN_4BED_BED && !p.infantWithoutSeat()) {
                if (!PricingService.bedSaleOpen(trip))
                    throw new BusinessException(who + "η διάθεση κρεβατιού σε 4κλινη ισχύει μόνο Ιούλιο–Αύγουστο, όταν την έχει ενεργοποιήσει η εταιρεία (FR-ADM-07)");
                if (!"M".equals(p.gender()) && !"F".equals(p.gender()))
                    throw new BusinessException(who + "για κρεβάτι σε κοινή καμπίνα δηλώστε φύλο (οι καμπίνες είναι ίδιου φύλου)");
            }
            if (d == DiscountType.DISABLED_50) disabled++;
            if (d == DiscountType.DISABLED_COMPANION_50) companions++;
        }
        if (companions > disabled) throw new BusinessException("Η έκπτωση συνοδού ισχύει για 1 συνοδό ανά επιβάτη ΑμεΑ (BR-06)");
        if (adults == 0) throw new BusinessException("Απαιτείται τουλάχιστον ένας ενήλικος επιβάτης");
        if (passengers.stream().filter(PassengerData::infantWithoutSeat).count() > adults)
            throw new BusinessException("Κάθε βρέφος χωρίς θέση χρειάζεται έναν ενήλικο συνοδό");

        Booking b = new Booking(bookingCode);
        b.setTripId(trip.getTripId());
        b.setCustomerId(customerId);
        b.setPromoCode(promoCode);
        for (int i = 0; i < passengers.size(); i++) b.getPassengerTickets().add(tickets.createPassengerTicket(bookingCode, i, passengers.get(i)));

        for (int i = 0; i < vehicles.size(); i++) {
            VehicleData v = vehicles.get(i);
            if (v.category() == null) throw new BusinessException("Όχημα " + (i + 1) + ": επιλέξτε κατηγορία");
            if (v.licensePlate() == null || v.licensePlate().isBlank()) throw new BusinessException("Όχημα " + (i + 1) + ": απαιτείται αριθμός κυκλοφορίας (FR-BK-05)");
            if (v.driverIndex() < 0 || v.driverIndex() >= passengers.size()) throw new BusinessException("Όχημα " + (i + 1) + ": επιλέξτε οδηγό από τους επιβάτες (FR-BK-06)");
            PassengerTicket driver = b.getPassengerTickets().get(v.driverIndex());
            if (!driver.isAdultOn(dep)) throw new BusinessException("Όχημα " + (i + 1) + ": ο οδηγός πρέπει να είναι ενήλικος (BR-02)");
            b.getVehicleTickets().add(tickets.createVehicleTicket(bookingCode, i, v, driver));
        }
        return b;
    }
}
