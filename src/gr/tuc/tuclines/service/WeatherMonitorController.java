package gr.tuc.tuclines.service;

import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.policy.Policies;
import gr.tuc.tuclines.service.policy.WeatherPolicy;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * UC-23: αποθήκευση δελτίων καιρού και εφαρμογή της πολιτικής καιρού στα δρομολόγια των επόμενων ημερών.
 * Εξαρτάται μόνο από το WeatherBulletin (κοινό για MeteoSub/ΕΜΥ) και τη WeatherPolicy (Strategy).
 */
public class WeatherMonitorController {
    public static final int LOOKAHEAD_HOURS = 48;
    private final ServiceContext ctx;
    private final TripOperationsService ops;

    public WeatherMonitorController(ServiceContext ctx, TripOperationsService ops) { this.ctx = ctx; this.ops = ops; }

    /** Αποθήκευση νέων δελτίων (μία φορά ανά id), απόρριψη άκυρων, εφαρμογή «supersedes». */
    public List<String> ingest(List<WeatherBulletin> incoming) {
        List<String> log = new ArrayList<>();
        incoming.sort(Comparator.comparing(WeatherBulletin::getIssuedAt, Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(WeatherBulletin::getBulletinId));
        for (WeatherBulletin b : incoming) {
            if (ctx.db.bulletins.find(b.getBulletinId()).isPresent()) continue;
            String invalid = validate(b);
            if (invalid != null) { log.add("Απορρίφθηκε δελτίο " + b.getBulletinId() + ": " + invalid); continue; }
            if (b.getSupersedes() != null)
                ctx.db.bulletins.find(b.getSupersedes()).ifPresent(old -> { old.setSuperseded(true); ctx.db.bulletins.save(old); });
            ctx.db.bulletins.save(b);
            log.add("Δελτίο " + b.getBulletinId() + " " + b.getPortCode() + " " + b.getKind()
                    + (b.getWindBft() == null ? "" : " " + b.getWindBft() + " Bft") + " " + b.getValidFrom() + "–" + b.getValidTo()
                    + (b.getSupersedes() == null ? "" : " (αντικαθιστά " + b.getSupersedes() + ")"));
        }
        return log;
    }

    private String validate(WeatherBulletin b) {
        if (ctx.db.ports.find(b.getPortCode()).isEmpty()) return "άγνωστο λιμάνι " + b.getPortCode();
        if (b.getValidFrom() == null || b.getValidTo() == null || !b.getValidTo().isAfter(b.getValidFrom())) return "μη έγκυρο διάστημα ισχύος";
        if (b.getWindBft() != null && (b.getWindBft() < 0 || b.getWindBft() > 12)) return "ένταση ανέμου εκτός 0–12";
        if (b.getKind() == WeatherBulletin.Kind.WIND_FORECAST && b.getWindBft() == null) return "πρόγνωση ανέμου χωρίς Bft";
        return null;
    }

    /** Εφαρμογή της πολιτικής στα δρομολόγια που αναχωρούν τις επόμενες 48 ώρες. */
    public List<String> evaluate(LocalDateTime now) {
        List<String> log = new ArrayList<>();
        WeatherPolicy policy = Policies.weather();
        List<WeatherBulletin> active = ctx.db.bulletins.findWhere(b -> !b.isSuperseded() && b.getValidTo().isAfter(now));
        if (active.isEmpty()) return log;
        List<Trip> trips = ctx.db.trips.findWhere(t -> (t.getStatus() == TripStatus.SCHEDULED || t.getStatus() == TripStatus.CHECK_IN_OPEN
                        || t.getStatus() == TripStatus.CHECK_IN_CLOSED || t.getStatus() == TripStatus.DELAYED)
                        && t.effectiveDeparture().isBefore(now.plusHours(LOOKAHEAD_HOURS)) && !t.effectiveDeparture().isBefore(now))
                .stream().sorted(Comparator.comparing(Trip::getDepartureDateTime).thenComparing(Trip::getTripId)).toList();
        for (Trip t : trips) {
            List<WeatherBulletin> port = active.stream().filter(b -> b.getPortCode().equals(t.getFromPort())).toList();
            if (port.isEmpty()) continue;
            Ship ship = ctx.db.ships.find(t.getShipCode()).orElseThrow();
            WeatherPolicy.Decision d = policy.decide(t, ship, port, ctx.cfg());
            switch (d.action()) {
                case DELAY -> { if (ops.delayTrip(t, d.totalDelayMinutes(), d.reason())) log.add(t.getTripId() + ": καθυστέρηση +" + d.totalDelayMinutes() + "' – " + d.reason()); }
                case CANCEL -> {
                    List<String> affected = ops.cancelTrip(t, d.reason());
                    log.add(t.getTripId() + ": ΑΚΥΡΩΣΗ – " + d.reason() + " (" + affected.size() + " κρατήσεις, πλήρης επιστροφή)");
                }
                default -> { }
            }
        }
        return log;
    }

    public List<WeatherBulletin> recent(int n) {
        return ctx.db.read(() -> ctx.db.bulletins.findAll().stream()
                .sorted(Comparator.comparing(WeatherBulletin::getIssuedAt, Comparator.nullsLast(Comparator.reverseOrder()))).limit(n).toList());
    }
}
