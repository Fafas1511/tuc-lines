package gr.tuc.tuclines.service.chain;

import gr.tuc.tuclines.dao.Json;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.PassengerData;
import gr.tuc.tuclines.service.PricingService;
import gr.tuc.tuclines.service.ServiceContext;
import gr.tuc.tuclines.service.TicketFactory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [Chain of Responsibility – ConcreteHandler] ISSUE: αντιστοιχίζει τους επιβάτες/οχήματα του αιτήματος στις θέσεις
 * της δέσμευσης, ελέγχει τα στοιχεία (ονόματα, ηλικίες, δικαιολογητικά, ενήλικος οδηγός), τιμολογεί και υπολογίζει
 * τη χρέωση του πρακτορείου = καθαρός ναύλος × (1 − προμήθεια) + τέλη υπηρεσίας (FR-AGNC-06).
 * Οι αλλαγές γίνονται μέσα στη συναλλαγή του αιτήματος· αν επόμενος κρίκος απορρίψει, γίνεται rollback.
 */
public class IssueData extends AgencyRequestHandler {
    private final TicketFactory tickets;
    private final PricingService pricing;
    public IssueData(TicketFactory tickets, PricingService pricing) { this.tickets = tickets; this.pricing = pricing; }

    @Override protected String check(AgencyRequestContext c) {
        Booking b = c.booking;
        List<Map<String, Object>> pax = Json.list(c.payload, "passengers");
        if (pax.isEmpty()) return "Το αίτημα έκδοσης δεν περιέχει επιβάτες";
        long seats = b.getPassengerTickets().stream().filter(PassengerTicket::isActive).count();
        if (pax.size() != seats) return "Ο αριθμός επιβατών (" + pax.size() + ") δεν αντιστοιχεί στις θέσεις της δέσμευσης (" + seats + ")";
        LocalDate dep = c.trip.getDepartureDateTime().toLocalDate();
        Map<Integer, PassengerTicket> byExternal = new HashMap<>();
        for (Map<String, Object> p : pax) {
            Integer idx = Json.integerOrNull(p, "index");
            if (idx == null) return "Επιβάτης χωρίς index";
            String first = Json.str(p, "firstName"), last = Json.str(p, "lastName");
            if (first == null || first.isBlank() || last == null || last.isBlank()) return "Επιβάτης " + idx + ": λείπει το ονοματεπώνυμο";
            LocalDate birth;
            try { birth = LocalDate.parse(Json.str(p, "birthDate")); } catch (RuntimeException e) { return "Επιβάτης " + idx + ": μη έγκυρη ημερομηνία γέννησης"; }
            int age = Period.between(birth, dep).getYears();
            DiscountType d = DiscountType.fromAgency(Json.str(p, "discountCategory"));
            if (d == null) return "Επιβάτης " + idx + ": άγνωστη κατηγορία έκπτωσης " + Json.str(p, "discountCategory");
            String doc = Json.str(p, "discountDocument");
            if (d.needsDocument && (doc == null || doc.isBlank())) return "Επιβάτης " + idx + ": λείπει δικαιολογητικό για " + d.agencyCode;
            if (d == DiscountType.CHILD_50 && (age < 5 || age > 11)) return "Επιβάτης " + idx + ": η έκπτωση CHILD ισχύει για 5–11 ετών";
            Integer accIdx = Json.integerOrNull(p, "accommodationIndex");
            Integer cabinNo = Json.integerOrNull(p, "cabinNo");
            boolean infant = accIdx == null;
            if (infant && age > 4) return "Επιβάτης " + idx + ": χωρίς θέση επιτρέπεται μόνο για βρέφη 0–4";
            if (d == DiscountType.INFANT_FREE && age > 4) return "Επιβάτης " + idx + ": η έκπτωση INFANT ισχύει για 0–4 ετών";
            PassengerTicket slot = b.getPassengerTickets().stream().filter(t -> t.isActive() && t.isPlaceholder() && t.getExternalIndex() == null
                    && (infant ? t.isInfantWithoutSeat()
                    : !t.isInfantWithoutSeat() && accIdx.equals(t.getAccommodationIndex())
                      && (!t.getAccommodation().isCabin() || (cabinNo != null && cabinNo.equals(t.getCabinNo())))))
                    .findFirst().orElse(null);
            if (slot == null) return "Επιβάτης " + idx + ": δεν υπάρχει αντίστοιχη θέση στη δέσμευση (accommodationIndex " + accIdx
                    + (cabinNo == null ? "" : ", cabinNo " + cabinNo) + ")";
            tickets.fill(slot, new PassengerData(first.trim() + " " + last.trim(), birth, Json.str(p, "idDocument"), Json.str(p, "sex"),
                    Json.str(p, "nationality"), slot.getAccommodation(), infant && d == DiscountType.NONE ? DiscountType.INFANT_FREE : d, doc, false, infant));
            slot.setExternalIndex(idx);
            byExternal.put(idx, slot);
        }
        List<Map<String, Object>> veh = Json.list(c.payload, "vehicles");
        if (veh.size() != b.getVehicleTickets().stream().filter(Ticket::isActive).count())
            return "Ο αριθμός οχημάτων δεν αντιστοιχεί στη δέσμευση";
        for (Map<String, Object> v : veh) {
            Integer idx = Json.integerOrNull(v, "index");
            VehicleCategory vc = VehicleCategory.fromAgency(Json.str(v, "category"));
            String plate = Json.str(v, "plateNumber");
            if (vc == null) return "Όχημα " + idx + ": άγνωστη κατηγορία";
            if (plate == null || plate.isBlank()) return "Όχημα " + idx + ": λείπει ο αριθμός κυκλοφορίας";
            PassengerTicket driver = byExternal.get(Json.integerOrNull(v, "driverIndex"));
            if (driver == null) return "Όχημα " + idx + ": ο οδηγός πρέπει να είναι επιβάτης της κράτησης";
            if (!driver.isAdultOn(dep)) return "Όχημα " + idx + ": ο οδηγός πρέπει να είναι ενήλικος";
            VehicleTicket slot = b.getVehicleTickets().stream().filter(t -> t.isActive() && t.getLicensePlate() == null && t.getCategory() == vc)
                    .findFirst().orElse(null);
            if (slot == null) return "Όχημα " + idx + ": δεν υπάρχει δεσμευμένη θέση " + vc.agencyCode;
            slot.setLicensePlate(plate.trim().toUpperCase());
            slot.setDriverIndex(driver.getIndex());
            slot.setExternalIndex(idx);
        }
        long adults = b.activePassengers().stream().filter(p -> p.isAdultOn(dep)).count();
        long infants = b.activePassengers().stream().filter(PassengerTicket::isInfantWithoutSeat).count();
        if (adults == 0) return "Απαιτείται τουλάχιστον ένας ενήλικος επιβάτης";
        if (infants > adults) return "Κάθε βρέφος χωρίς θέση χρειάζεται ενήλικο συνοδό";
        pricing.price(b, c.trip);
        BigDecimal keep = BigDecimal.ONE.subtract(c.agency.getCommissionPercentage().movePointLeft(2));
        c.charge = ServiceContext.money(PricingService.netFares(b).multiply(keep).add(PricingService.serviceFees(b)));
        return null;
    }
}
