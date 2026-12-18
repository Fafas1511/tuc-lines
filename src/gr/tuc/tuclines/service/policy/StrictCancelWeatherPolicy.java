package gr.tuc.tuclines.service.policy;

import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.model.Ship;
import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.WeatherBulletin;

import java.util.List;

/** Αυστηρή εναλλακτική: κάθε απαγορευτικό ή άνεμος πάνω από το όριο που καλύπτει την αναχώρηση → ακύρωση. */
public class StrictCancelWeatherPolicy implements WeatherPolicy {
    @Override public Decision decide(Trip trip, Ship ship, List<WeatherBulletin> active, CompanyConfig cfg) {
        for (WeatherBulletin b : active) {
            if (!b.covers(trip.effectiveDeparture())) continue;
            if (b.getKind() == WeatherBulletin.Kind.DEPARTURE_BAN)
                return new Decision(Action.CANCEL, 0, "Απαγορευτικό απόπλου στο " + b.getPortCode());
            int limit = ship.isHighSpeed() ? cfg.getHighSpeedMaxBeaufort() : cfg.getConventionalWarnBeaufort();
            if (b.getWindBft() != null && b.getWindBft() >= limit)
                return new Decision(Action.CANCEL, 0, "Άνεμος " + b.getWindBft() + " Bft στο " + b.getPortCode());
        }
        return Decision.NONE;
    }
    @Override public String name() { return "STRICT_CANCEL"; }
}
