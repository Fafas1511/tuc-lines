package gr.tuc.tuclines.service.chain;

import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.dao.DataStore;
import gr.tuc.tuclines.dao.Json;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.InventoryService;
import gr.tuc.tuclines.service.PricingService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

/** [PATTERN: Chain of Responsibility – ConcreteHandlers] Οι κρίκοι των αλυσίδων ελέγχου αιτημάτων πρακτορείων. */
public final class Handlers {
    private Handlers() { }

    /** Το πρακτορείο υπάρχει στο σύστημα. */
    public static class KnownAgency extends AgencyRequestHandler {
        private final DataStore db;
        public KnownAgency(DataStore db) { this.db = db; }
        protected String check(AgencyRequestContext c) {
            c.agency = db.agencies.find(c.request.getAgencyCode()).orElse(null);
            return c.agency == null ? "Άγνωστο πρακτορείο " + c.request.getAgencyCode() : null;
        }
    }

    /** RESERVE: το δρομολόγιο υπάρχει, δεν έχει ακυρωθεί/αναχωρήσει και η δέσμευση προλαβαίνει να ισχύσει. */
    public static class SailingAvailable extends AgencyRequestHandler {
        private final DataStore db;
        public SailingAvailable(DataStore db) { this.db = db; }
        protected String check(AgencyRequestContext c) {
            Map<String, Object> s = Json.map(c.payload, "sailing");
            if (s == null) return "Λείπει το sailing";
            String id = Json.str(s, "sailingId");
            Trip t = id == null ? null : db.trips.find(id).orElse(null);
            if (t == null && Json.str(s, "departure") != null) {
                LocalDateTime dep = LocalDateTime.parse(Json.str(s, "departure"));
                t = db.trips.findWhere(x -> x.getFromPort().equals(Json.str(s, "fromPort")) && x.getToPort().equals(Json.str(s, "toPort"))
                        && x.getDepartureDateTime().equals(dep)).stream().findFirst().orElse(null);
            }
            if (t == null) return id == null ? "Το δρομολόγιο δεν υπάρχει στο πρόγραμμα" : "Άγνωστο δρομολόγιο " + id;
            c.trip = t;
            if (t.getStatus() == TripStatus.CANCELLED) return "Το δρομολόγιο " + t.getTripId() + " έχει ακυρωθεί" + (t.getCancelReason() == null ? "" : " (" + t.getCancelReason() + ")");
            if (!t.canSell(c.now, CompanyConfig.getInstance().getSalesCloseMinutes())) return "Οι πωλήσεις για το δρομολόγιο " + t.getTripId() + " έχουν κλείσει";
            CompanyConfig cfg = CompanyConfig.getInstance();
            LocalDateTime a = c.now.plusHours(cfg.getAgencyHoldHours());
            LocalDateTime b = t.effectiveDeparture().minusHours(cfg.getAgencyHoldEndsBeforeDepartureHours());
            c.holdUntil = a.isBefore(b) ? a : b;
            if (!c.holdUntil.isAfter(c.now))
                return "Δέσμευση πρακτορείου δεν επιτρέπεται λιγότερο από " + cfg.getAgencyHoldEndsBeforeDepartureHours() + " ώρες πριν την αναχώρηση";
            return null;
        }
    }

    /** RESERVE: έγκυρο περιεχόμενο (κατηγορίες, ποσότητες, άτομα ανά καμπίνα, μοναδικό agencyRef). */
    public static class ReservationContent extends AgencyRequestHandler {
        private final DataStore db;
        public ReservationContent(DataStore db) { this.db = db; }
        protected String check(AgencyRequestContext c) {
            if (c.request.getAgencyRef() == null || c.request.getAgencyRef().isBlank()) return "Λείπει το agencyRef";
            if (db.bookings.findByAgencyRef(c.agency.getAgencyCode(), c.request.getAgencyRef()).isPresent())
                return "Το agencyRef " + c.request.getAgencyRef() + " χρησιμοποιείται ήδη";
            int persons = 0;
            for (Map<String, Object> l : Json.list(c.payload, "accommodations")) {
                AccommodationType t = AccommodationType.fromAgency(Json.str(l, "category"));
                if (t == null) return "Άγνωστη κατηγορία θέσης " + Json.str(l, "category");
                int q = Json.integer(l, "quantity", 0);
                if (q <= 0) return "Μη έγκυρη ποσότητα για " + t.agencyCode;
                int occ = t.isCabin() ? Json.integer(l, "occupantsPerCabin", t.beds) : 1;
                if (occ < 1 || occ > t.beds) return "Μη έγκυρος αριθμός ατόμων ανά καμπίνα " + t.agencyCode + " (" + occ + ")";
                c.lines.add(new AgencyRequestContext.Line(t, q, occ));
                persons += t.isCabin() ? q * occ : q;
            }
            if (c.lines.isEmpty()) return "Το αίτημα δεν περιέχει θέσεις";
            for (Map<String, Object> v : Json.list(c.payload, "vehicles")) {
                VehicleCategory vc = VehicleCategory.fromAgency(Json.str(v, "category"));
                if (vc == null) return "Άγνωστη κατηγορία οχήματος " + Json.str(v, "category");
                int q = Json.integer(v, "quantity", 0);
                if (q <= 0) return "Μη έγκυρη ποσότητα οχημάτων";
                c.vehicles.merge(vc, q, Integer::sum);
            }
            c.infantsWithoutSeat = Json.integer(c.payload, "infantsWithoutSeat", 0);
            if (persons + c.infantsWithoutSeat > 9) return "Μέγιστο 9 επιβάτες ανά κράτηση (BR-02)";
            return null;
        }
    }

    /** RESERVE: διαθεσιμότητα στο κοινό απόθεμα, εξαιρώντας το όριο ασφαλείας λιμένα (FR-BK-20). */
    public static class Availability extends AgencyRequestHandler {
        private final InventoryService inv;
        private final PricingService pricing;
        public Availability(InventoryService inv, PricingService pricing) { this.inv = inv; this.pricing = pricing; }
        protected String check(AgencyRequestContext c) {
            Map<AccommodationType, Integer> places = new java.util.EnumMap<>(AccommodationType.class);
            for (var l : c.lines) {
                if (!pricing.hasTariff(c.trip, l.type().name())) return "Η κατηγορία " + l.type().agencyCode + " δεν διατίθεται στη γραμμή " + c.trip.getRouteId();
                places.merge(l.type(), l.quantity(), Integer::sum);
            }
            for (var v : c.vehicles.keySet())
                if (!pricing.hasTariff(c.trip, v.name())) return "Η κατηγορία οχήματος " + v.agencyCode + " δεν διατίθεται στη γραμμή " + c.trip.getRouteId();
            return inv.checkAvailability(c.trip, places, c.vehicles, true);
        }
    }

    /** ISSUE/CANCEL: η κράτηση του agencyRef υπάρχει και βρίσκεται σε επιτρεπτή κατάσταση. */
    public static class BookingRef extends AgencyRequestHandler {
        private final DataStore db;
        private final Set<BookingStatus> allowed;
        public BookingRef(DataStore db, Set<BookingStatus> allowed) { this.db = db; this.allowed = allowed; }
        protected String check(AgencyRequestContext c) {
            String ref = c.request.getAgencyRef();
            if (ref == null) return "Λείπει το agencyRef";
            c.booking = db.bookings.findByAgencyRef(c.agency.getAgencyCode(), ref).orElse(null);
            if (c.booking == null) return "Δεν υπάρχει δέσμευση με agencyRef " + ref;
            if (c.booking.getStatus() == BookingStatus.EXPIRED) return "Η δέσμευση " + ref + " έληξε και οι θέσεις αποδεσμεύτηκαν";
            if (!allowed.contains(c.booking.getStatus())) return "Η κράτηση " + ref + " είναι σε κατάσταση " + c.booking.getStatus();
            c.trip = db.trips.find(c.booking.getTripId()).orElse(null);
            if (c.trip == null) return "Άγνωστο δρομολόγιο της κράτησης";
            if (c.trip.getStatus() == TripStatus.CANCELLED) return "Το δρομολόγιο έχει ακυρωθεί";
            if (c.trip.getStatus() == TripStatus.DEPARTED || c.trip.getStatus() == TripStatus.COMPLETED) return "Το δρομολόγιο έχει αναχωρήσει";
            return null;
        }
    }

    /** ISSUE: η δέσμευση δεν έχει λήξει. */
    public static class HoldStillValid extends AgencyRequestHandler {
        protected String check(AgencyRequestContext c) {
            return c.booking.getExpiresAt() != null && !c.now.isBefore(c.booking.getExpiresAt())
                    ? "Η δέσμευση έληξε στις " + c.booking.getExpiresAt() : null;
        }
    }

    /** ISSUE: έλεγχος πιστωτικού ορίου πριν την έκδοση (FR-AGNC-07/08). Το ctx.charge έχει υπολογιστεί από τον IssueData. */
    public static class CreditLimit extends AgencyRequestHandler {
        protected String check(AgencyRequestContext c) {
            BigDecimal after = c.agency.getCurrentBalanceDebt().add(c.charge);
            if (after.compareTo(c.agency.getCreditLimit()) > 0)
                return "Υπέρβαση πιστωτικού ορίου: οφειλή " + c.agency.getCurrentBalanceDebt() + " + " + c.charge + " > όριο " + c.agency.getCreditLimit();
            return null;
        }
    }

    /** SETTLEMENT: έγκυρο ποσό/νόμισμα και μη επαναλαμβανόμενη αναφορά πληρωμής. */
    public static class SettlementContent extends AgencyRequestHandler {
        private final DataStore db;
        public SettlementContent(DataStore db) { this.db = db; }
        protected String check(AgencyRequestContext c) {
            BigDecimal amount = Json.dec(c.payload, "amount");
            if (amount == null || amount.signum() <= 0) return "Μη έγκυρο ποσό εξόφλησης";
            String cur = Json.str(c.payload, "currency");
            if (cur != null && !"EUR".equals(cur)) return "Υποστηρίζεται μόνο το νόμισμα EUR";
            String ref = Json.str(c.payload, "paymentReference");
            if (ref == null || ref.isBlank()) return "Λείπει το paymentReference";
            if (!db.ledger.findWhere(t -> t.type() == TransactionType.AGENCY_DEPOSIT && ref.equals(t.bankReferenceCode())).isEmpty())
                return "Η εξόφληση " + ref + " έχει ήδη καταχωριστεί";
            c.settlementAmount = amount;
            c.paymentReference = ref;
            return null;
        }
    }
}
