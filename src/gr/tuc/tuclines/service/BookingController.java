package gr.tuc.tuclines.service;

import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.model.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Αναζήτηση, κράτηση και πληρωμή (UC-01, UC-04, UC-05, UC-06, UC-09). */
public class BookingController {
    /** Γραμμή αποτελεσμάτων αναζήτησης (FR-SRCH-03). */
    public record TripOffer(Trip trip, Ship ship, Map<AccommodationType, Integer> places, Map<VehicleCategory, Integer> vehicles,
                            BigDecimal fromPrice, boolean enough) { }

    private final ServiceContext ctx;
    private final PricingService pricing;
    private final InventoryService inventory;
    private final TicketFactory tickets = new TicketFactory();

    public BookingController(ServiceContext ctx, PricingService pricing, InventoryService inventory) {
        this.ctx = ctx; this.pricing = pricing; this.inventory = inventory;
    }
    public PricingService pricing() { return pricing; }

    /** UC-01: δρομολόγια της επιλεγμένης και της επόμενης ημέρας (FR-SRCH-01..05). Δεν απαιτεί σύνδεση. */
    public List<TripOffer> search(String from, String to, LocalDate date, int passengers, int vehicles) {
        if (from == null || to == null) throw new BusinessException("Επιλέξτε λιμάνι αναχώρησης και άφιξης");
        if (from.equals(to)) throw new BusinessException("Το λιμάνι αναχώρησης και το λιμάνι άφιξης δεν μπορεί να είναι ίδια");
        if (passengers < 1 || passengers > BookingBuilder.MAX_PASSENGERS) throw new BusinessException("Επιβάτες: 1 έως 9");
        return ctx.db.read(() -> {
            List<TripOffer> out = new ArrayList<>();
            for (Trip t : ctx.db.trips.findByPortsAndDates(from, to, date, date.plusDays(1))) {
                if (!t.canSell(ctx.now(), ctx.cfg().getSalesCloseMinutes())) continue;
                Ship ship = ctx.db.ships.find(t.getShipCode()).orElse(null);
                Map<AccommodationType, Integer> places = new EnumMap<>(AccommodationType.class);
                for (AccommodationType a : AccommodationType.values())
                    if (t.capacity(a) > 0 && pricing.hasTariff(t, a.name())) places.put(a, t.available(a));
                Map<VehicleCategory, Integer> veh = new EnumMap<>(VehicleCategory.class);
                for (VehicleCategory v : VehicleCategory.values())
                    if (v.bookableOnline && t.capacity(v) > 0 && pricing.hasTariff(t, v.name())) veh.put(v, t.available(v));
                BigDecimal fromPrice = null;
                for (AccommodationType a : places.keySet())
                    if (!a.isCabin()) { BigDecimal p = pricing.tariff(t, a.name()); if (fromPrice == null || p.compareTo(fromPrice) < 0) fromPrice = p; }
                int seatsFree = places.entrySet().stream().mapToInt(e -> e.getKey().isCabin() ? e.getValue() * e.getKey().beds : e.getValue()).sum();
                int vehFree = veh.values().stream().mapToInt(Integer::intValue).sum();
                out.add(new TripOffer(t, ship, places, veh, fromPrice, seatsFree >= passengers && vehFree >= vehicles));
            }
            return out;
        });
    }

    /**
     * UC-04 (+UC-05, UC-10, UC-11): «Δέσμευση & Υπολογισμός Κόστους». Δημιουργεί κράτηση PENDING_PAYMENT και
     * δεσμεύει το απόθεμα για 15 λεπτά.
     */
    public Booking reserve(String customerId, String tripId, Consumer<BookingBuilder> form) {
        return ctx.db.tx(() -> {
            Customer c = ctx.db.customers.find(customerId).orElseThrow(() -> new BusinessException("Απαιτείται σύνδεση για κράτηση (FR-AUTH-04)"));
            if (c.isBlockedOn(ctx.now().toLocalDate()))
                throw new BusinessException("Ο λογαριασμός σας δεν μπορεί να κάνει νέες δεσμεύσεις έως το τέλος της ημέρας λόγω πολλών ληγμένων κρατήσεων (BR-11)");
            Trip trip = ctx.db.trips.find(tripId).orElseThrow(() -> new BusinessException("Άγνωστο δρομολόγιο"));
            if (!trip.canSell(ctx.now(), ctx.cfg().getSalesCloseMinutes()))
                throw new BusinessException("Οι πωλήσεις για αυτό το δρομολόγιο έχουν κλείσει");
            BookingBuilder builder = new BookingBuilder(tickets).code(ctx.newBookingCode()).trip(trip).customer(customerId);
            form.accept(builder);
            Booking b = builder.build();
            for (VehicleTicket v : b.getVehicleTickets())
                if (!v.getCategory().bookableOnline) throw new BusinessException("Η κατηγορία " + v.getCategory().label + " δεν κλείνεται online");
            inventory.allocate(trip, b, false);
            pricing.price(b, trip);
            b.setCreatedAt(ctx.now());
            b.setExpiresAt(ctx.now().plusMinutes(ctx.cfg().getCustomerHoldMinutes()));
            b.setSalesChannel(SalesChannel.WEB);
            ctx.db.trips.save(trip);
            ctx.db.bookings.save(b);
            return b;
        });
    }

    /** Ακύρωση μιας ανολοκλήρωτης δέσμευσης από τον πελάτη (π.χ. «Πίσω»). */
    public void abandon(String customerId, String code) {
        ctx.db.tx(() -> {
            Booking b = own(customerId, code);
            if (b.getStatus() != BookingStatus.PENDING_PAYMENT) return;
            if (b.getPendingPaymentId() != null) throw new BusinessException("Εκκρεμεί πληρωμή IRIS – η δέσμευση διατηρείται μέχρι να κριθεί");
            Trip t = ctx.db.trips.find(b.getTripId()).orElseThrow();
            inventory.releaseAll(t, b);
            b.cancel();
            ctx.db.trips.save(t);
            ctx.db.bookings.save(b);
        });
    }

    public List<Booking> myBookings(String customerId) { return ctx.db.read(() -> ctx.db.bookings.findByCustomer(customerId)); }
    public Trip trip(String id) { return ctx.db.read(() -> ctx.db.trips.find(id).orElse(null)); }
    public Booking booking(String code) { return ctx.db.read(() -> ctx.db.bookings.find(code).orElse(null)); }

    private Booking own(String customerId, String code) {
        Booking b = ctx.db.bookings.find(code).orElseThrow(() -> new BusinessException("Άγνωστη κράτηση"));
        if (customerId != null && !customerId.equals(b.getCustomerId())) throw new BusinessException("Η κράτηση δεν ανήκει στον λογαριασμό σας");
        return b;
    }

    /** Κείμενο e-ticket για λήψη/εκτύπωση (FR-BK-16, FR-BK-17). */
    public String eTickets(String code) {
        return ctx.db.read(() -> {
            Booking b = ctx.db.bookings.find(code).orElseThrow();
            Trip t = ctx.db.trips.find(b.getTripId()).orElseThrow();
            Ship s = ctx.db.ships.find(t.getShipCode()).orElse(null);
            StringBuilder sb = new StringBuilder();
            for (Ticket x : b.allTickets()) {
                if (!x.isActive()) continue;
                sb.append("==================== TUC LINES · E-TICKET ====================\n");
                sb.append("Εισιτήριο: ").append(x.getTicketNumber()).append("    Κράτηση: ").append(b.getBookingCode()).append('\n');
                sb.append("Δρομολόγιο: ").append(t.getFromPort()).append(" → ").append(t.getToPort()).append("   ")
                        .append(NotificationController.F.format(t.effectiveDeparture())).append("   Πλοίο: ").append(s == null ? t.getShipCode() : s.getName()).append('\n');
                sb.append(x.describe()).append('\n');
                if (x instanceof PassengerTicket p && !p.isPlaceholder())
                    sb.append("Ημ. γέννησης: ").append(p.getBirthDate()).append("   ΑΔΤ/Διαβ.: ").append(p.getIdOrPassportNumber() == null ? "-" : p.getIdOrPassportNumber())
                            .append("   Έκπτωση: ").append(p.getDiscountType().label).append('\n');
                sb.append("Ναύλος: ").append(ServiceContext.eur(x.getBaseFare()))
                        .append(x.getDiscountAmount().signum() > 0 ? "  Έκπτωση: −" + ServiceContext.eur(x.getDiscountAmount()) : "")
                        .append("  Τέλος: ").append(ServiceContext.eur(x.serviceFee())).append("  Σύνολο: ").append(ServiceContext.eur(x.total())).append('\n');
                sb.append("Check-in: ανοίγει 3 ώρες πριν, κλείνει 30' πριν τον απόπλου.\n\n");
            }
            return sb.toString();
        });
    }
}
