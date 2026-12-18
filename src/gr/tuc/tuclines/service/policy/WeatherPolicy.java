package gr.tuc.tuclines.service.policy;

import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.model.Ship;
import gr.tuc.tuclines.model.Trip;
import gr.tuc.tuclines.model.WeatherBulletin;

import java.util.List;

/**
 * [PATTERN: Strategy] Πολιτική καιρού: για ένα δρομολόγιο και τα ενεργά δελτία του λιμανιού αναχώρησης,
 * αποφασίζει κανονική εκτέλεση, καθυστέρηση ή ακύρωση. Αλλάζει από τον διαχειριστή χωρίς αλλαγή στον
 * WeatherMonitorController ή στη λογική επιστροφών.
 */
public interface WeatherPolicy {
    enum Action { NONE, DELAY, CANCEL }
    record Decision(Action action, int totalDelayMinutes, String reason) {
        public static final Decision NONE = new Decision(Action.NONE, 0, null);
    }
    Decision decide(Trip trip, Ship ship, List<WeatherBulletin> activeBulletins, CompanyConfig cfg);
    String name();
}
