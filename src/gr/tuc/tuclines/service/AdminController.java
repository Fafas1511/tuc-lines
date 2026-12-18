package gr.tuc.tuclines.service;

import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.model.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Διαχείριση στόλου, τιμών, παραμέτρων, προτύπων και αντιγράφων δρομολογίων (UC-14, UC-15, UC-16). */
public class AdminController {
    private final ServiceContext ctx;
    public AdminController(ServiceContext ctx) { this.ctx = ctx; }

    // ------------------------------------------------------------------ Στόλος / λιμάνια / πρακτορεία / τιμές
    public void saveShip(Ship s) { ctx.db.tx(() -> ctx.db.ships.save(s)); }
    public void savePort(Port p) { ctx.db.tx(() -> ctx.db.ports.save(p)); }
    public void saveTariff(String routeId, boolean high, String category, BigDecimal price) {
        if (price == null || price.signum() < 0) throw new BusinessException("Μη έγκυρη τιμή");
        // Νέο αμετάβλητο αντικείμενο: οι πληρωμένες κρατήσεις κρατούν τις δικές τους τιμές (BR-04)
        ctx.db.tx(() -> ctx.db.tariffs.save(new TariffItem(routeId, high, category, ServiceContext.money(price))));
    }
    public void savePromo(String code, BigDecimal percent, LocalDate from, LocalDate to) {
        if (code == null || !code.trim().matches("[A-Za-z0-9]{3,20}")) throw new BusinessException("Ο κωδικός πρέπει να έχει 3–20 λατινικούς χαρακτήρες/ψηφία");
        if (percent == null || percent.signum() <= 0 || percent.compareTo(new BigDecimal("100")) > 0) throw new BusinessException("Ποσοστό 1–100");
        if (from == null || to == null || to.isBefore(from)) throw new BusinessException("Μη έγκυρο διάστημα ισχύος");
        ctx.db.tx(() -> ctx.db.promoCodes.save(new PromoCode(code.trim().toUpperCase(), percent, from, to)));
    }
    public void deletePromo(String code) { ctx.db.tx(() -> ctx.db.promoCodes.delete(code)); }
    public void saveAgency(String code, BigDecimal limit, BigDecimal commission, boolean major) {
        if (limit.compareTo(new BigDecimal("5000")) < 0 || limit.compareTo(new BigDecimal("20000")) > 0)
            throw new BusinessException("Το πιστωτικό όριο πρέπει να είναι 5.000 € – 20.000 € (BR-08)");
        if (commission.signum() < 0 || commission.compareTo(new BigDecimal("30")) > 0) throw new BusinessException("Μη έγκυρη προμήθεια");
        ctx.db.tx(() -> {
            Agency a = ctx.db.agencies.find(code).orElseThrow();
            a.setCreditLimit(ServiceContext.money(limit)); a.setCommissionPercentage(commission); a.setMajorAgency(major);
            ctx.db.agencies.save(a);
        });
    }
    /** Αποθήκευση παραμέτρων εταιρείας (CompanyConfig) μέσα σε συναλλαγή, ώστε να γραφτούν στο δίσκο. */
    public void updateConfig(Runnable change) { ctx.db.tx(change); }

    // ------------------------------------------------------------------ Πρότυπα (UC-15)
    public void saveTemplate(ScheduleTemplate t) {
        if (t.getDaysOfWeek() == null || !t.getDaysOfWeek().matches("[01]{7}")) throw new BusinessException("Ημέρες: 7 ψηφία 0/1 (Δευτέρα→Κυριακή)");
        if (t.getPeriodEnd().isBefore(t.getPeriodStart())) throw new BusinessException("Μη έγκυρη περίοδος");
        ctx.db.tx(() -> {
            Route r = ctx.db.routes.find(t.getRouteId()).orElseThrow(() -> new BusinessException("Άγνωστη γραμμή"));
            if (!r.connects(t.getFromPort(), t.getToPort())) throw new BusinessException("Τα λιμάνια δεν ανήκουν στη γραμμή " + r.getRouteId());
            if (ctx.db.ships.find(t.getShipCode()).isEmpty()) throw new BusinessException("Άγνωστο πλοίο");
            ctx.db.templates.save(t);
        });
    }
    public void deleteTemplate(String id) { ctx.db.tx(() -> ctx.db.templates.delete(id)); }

    /**
     * UC-16 / FR-ADM-03: μαζική παραγωγή αντιγράφων από πρότυπα για διάστημα.
     * [PATTERN: Prototype – Client] Για κάθε πρότυπο φτιάχνεται ΜΙΑ φορά ένα πρωτότυπο Trip με πλήρη χωρητικότητα και
     * χάρτη θέσεων του πλοίου· κάθε ημερομηνία παίρνει ένα {@link Trip#copy()} με αλλαγμένο μόνο id/ώρες, αντί να
     * ξαναχτίζεται από την αρχή η (μεγάλη) λίστα θέσεων/καμπινών.
     */
    public int generateTrips(LocalDate from, LocalDate to, String onlyTemplateId) {
        if (to.isBefore(from)) throw new BusinessException("Μη έγκυρο διάστημα");
        return ctx.db.tx(() -> {
            int created = 0;
            for (ScheduleTemplate tpl : ctx.db.templates.findAll()) {
                if (onlyTemplateId != null && !onlyTemplateId.equals(tpl.getTemplateId())) continue;
                Route route = ctx.db.routes.find(tpl.getRouteId()).orElse(null);
                Ship ship = ctx.db.ships.find(tpl.getShipCode()).orElse(null);
                if (route == null || ship == null) continue;
                Trip prototype = new Trip();
                prototype.setTemplateId(tpl.getTemplateId());
                prototype.setRouteId(route.getRouteId());
                prototype.setFromPort(tpl.getFromPort());
                prototype.setToPort(tpl.getToPort());
                prototype.applyShipCapacity(ship);
                for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                    if (!tpl.runsOn(d)) continue;
                    String id = tpl.getTemplateId() + "-" + d.toString().replace("-", "");   // = sailingId του Agency Service
                    if (ctx.db.trips.find(id).isPresent()) continue;
                    Trip t = prototype.copy();
                    t.setTripId(id);
                    t.setDepartureDateTime(LocalDateTime.of(d, tpl.getDepartureTime()));
                    t.setArrivalDateTime(t.getDepartureDateTime().plusMinutes(route.getDurationMinutes()));
                    ctx.db.trips.save(t);
                    created++;
                }
            }
            return created;
        });
    }

    /**
     * FR-ADM-04: τροποποίηση μεμονωμένου δρομολογίου (ώρα / αντικατάσταση πλοίου) με έλεγχο θέσης πλοίου
     * (να βρίσκεται στο λιμάνι αναχώρησης και να μην εκτελεί άλλο δρομολόγιο) και επάρκειας χωρητικότητας.
     */
    public void modifyTrip(String tripId, LocalTime newTime, String newShipCode) {
        ctx.db.tx(() -> {
            Trip t = ctx.db.trips.find(tripId).orElseThrow();
            if (t.getStatus() != TripStatus.SCHEDULED) throw new BusinessException("Τροποποιείται μόνο δρομολόγιο σε κατάσταση SCHEDULED");
            Route route = ctx.db.routes.find(t.getRouteId()).orElseThrow();
            LocalDateTime dep = newTime == null ? t.getDepartureDateTime() : LocalDateTime.of(t.getDepartureDateTime().toLocalDate(), newTime);
            LocalDateTime arr = dep.plusMinutes(route.getDurationMinutes());
            String shipCode = newShipCode == null ? t.getShipCode() : newShipCode;
            Ship ship = ctx.db.ships.find(shipCode).orElseThrow(() -> new BusinessException("Άγνωστο πλοίο"));
            for (Trip o : ctx.db.trips.findByShip(shipCode)) {
                if (o.getTripId().equals(tripId) || o.getStatus() == TripStatus.CANCELLED) continue;
                if (o.getDepartureDateTime().isBefore(arr.plusHours(1)) && o.effectiveArrival().isAfter(dep.minusHours(1)))
                    throw new BusinessException("Το πλοίο " + ship.getName() + " εκτελεί το " + o.getTripId() + " την ίδια ώρα");
            }
            Trip prev = ctx.db.trips.findByShip(shipCode).stream().filter(o -> o.getStatus() != TripStatus.CANCELLED && !o.getTripId().equals(tripId)
                    && !o.effectiveArrival().isAfter(dep)).max(java.util.Comparator.comparing(Trip::effectiveArrival)).orElse(null);
            if (prev != null && !prev.getToPort().equals(t.getFromPort()))
                throw new BusinessException("Το πλοίο " + ship.getName() + " θα βρίσκεται στο " + prev.getToPort() + " (μετά το " + prev.getTripId() + "), όχι στο " + t.getFromPort());
            if (!shipCode.equals(t.getShipCode())) {
                if (ship.getDeckCapacity() < t.getDeckUsed()) throw new BusinessException("Ανεπαρκές κατάστρωμα στο νέο πλοίο");
                for (VehicleCategory c : VehicleCategory.values())
                    if (ship.vehicleCapacity(c) < t.used(c)) throw new BusinessException("Ανεπαρκής χώρος " + c.label + " στο νέο πλοίο");
                java.util.Set<String> units = new java.util.HashSet<>();
                ship.getUnits().forEach(u -> units.add(u.number()));
                for (String occ : t.getOccupiedUnits().keySet())
                    if (!units.contains(occ)) throw new BusinessException("Η θέση/καμπίνα " + occ + " (πωλημένη) δεν υπάρχει στο νέο πλοίο");
                Map<VehicleCategory, Integer> used = new LinkedHashMap<>(t.getVehicleUsed());
                int deckUsed = t.getDeckUsed();
                t.applyShipCapacity(ship);
                t.getVehicleUsed().putAll(used);
                t.setDeckUsed(deckUsed);
            }
            boolean timeChanged = !dep.equals(t.getDepartureDateTime());
            t.setDepartureDateTime(dep);
            t.setArrivalDateTime(arr);
            ctx.db.trips.save(t);
            ctx.publish(DomainEvent.of(DomainEvent.Type.TRIP_CHANGED, t.getTripId(), null,
                    (timeChanged ? "νέα ώρα αναχώρησης " + dep.toLocalTime() : "") + (newShipCode != null ? " πλοίο " + ship.getName() : "")));
        });
    }

    public void cancelTripManually(TripOperationsService ops, PaymentController payments, String tripId, String reason) {
        ctx.db.tx(() -> ops.cancelTrip(ctx.db.trips.find(tripId).orElseThrow(), reason == null || reason.isBlank() ? "Ακύρωση από την εταιρεία" : reason));
        payments.settleAllRefunds();   // επιστροφές 100% στους παρόχους, εκτός κλειδώματος
    }

    public List<Trip> trips(LocalDate from, LocalDate to) {
        return ctx.db.read(() -> ctx.db.trips.findWhere(t -> !t.getDepartureDateTime().toLocalDate().isBefore(from)
                && !t.getDepartureDateTime().toLocalDate().isAfter(to)).stream()
                .sorted(java.util.Comparator.comparing(Trip::getDepartureDateTime)).toList());
    }
}
