package gr.tuc.tuclines.service.policy;

import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.model.Ship;
import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.WeatherBulletin;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Προεπιλογή (BR-09 + παράδειγμα εκφώνησης):
 *  - Απαγόρευση απόπλου που καλύπτει την αναχώρηση: αν λήγει έως maxDelayHours μετά την προγραμματισμένη
 *    αναχώρηση → καθυστέρηση έως τη λήξη, αλλιώς → ακύρωση.
 *  - Πρόγνωση ανέμου: ταχύπλοο με ≥ highSpeedMaxBeaufort → ακύρωση· συμβατικό με ≥ conventionalWarnBeaufort →
 *    καθυστέρηση έως τη λήξη της πρόγνωσης (ή ακύρωση αν ξεπερνά τις maxDelayHours).
 */
public class DelayThenCancelWeatherPolicy implements WeatherPolicy {
    @Override public Decision decide(Trip trip, Ship ship, List<WeatherBulletin> active, CompanyConfig cfg) {
        LocalDateTime scheduled = trip.getDepartureDateTime();
        LocalDateTime effective = trip.effectiveDeparture();
        LocalDateTime holdUntil = null;
        String reason = null;
        for (WeatherBulletin b : active) {
            if (!b.covers(effective)) continue;
            boolean blocks = switch (b.getKind()) {
                case DEPARTURE_BAN -> true;
                case WIND_FORECAST -> b.getWindBft() != null && (ship.isHighSpeed()
                        ? b.getWindBft() >= cfg.getHighSpeedMaxBeaufort() : b.getWindBft() >= cfg.getConventionalWarnBeaufort());
            };
            if (!blocks) continue;
            if (b.getKind() == WeatherBulletin.Kind.WIND_FORECAST && ship.isHighSpeed())
                return new Decision(Action.CANCEL, 0, "Άνεμος " + b.getWindBft() + " Bft στο " + b.getPortCode() + " – ακύρωση ταχυπλόου (όριο " + cfg.getHighSpeedMaxBeaufort() + " Bft)");
            if (holdUntil == null || b.getValidTo().isAfter(holdUntil)) {
                holdUntil = b.getValidTo();
                reason = b.getKind() == WeatherBulletin.Kind.DEPARTURE_BAN
                        ? "Απαγορευτικό απόπλου στο " + b.getPortCode() + " έως " + b.getValidTo().toLocalTime()
                        : "Άνεμος " + b.getWindBft() + " Bft στο " + b.getPortCode() + " έως " + b.getValidTo().toLocalTime();
            }
        }
        if (holdUntil == null) return Decision.NONE;
        long delay = Duration.between(scheduled, holdUntil).toMinutes();
        if (delay > cfg.getMaxDelayHours() * 60L)
            return new Decision(Action.CANCEL, 0, reason + " – η αναμονή ξεπερνά τις " + cfg.getMaxDelayHours() + " ώρες");
        return new Decision(Action.DELAY, (int) delay, reason);
    }
    @Override public String name() { return "DELAY_THEN_CANCEL"; }
}
