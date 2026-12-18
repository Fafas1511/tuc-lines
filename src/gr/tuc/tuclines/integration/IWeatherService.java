package gr.tuc.tuclines.integration;

import gr.tuc.tuclines.model.WeatherBulletin;

import java.time.LocalDateTime;
import java.util.List;

/**
 * [PATTERN: Object Adapter – Target] Υπηρεσία καιρού όπως τη βλέπει το σύστημα.
 * Σημ.: η υπογραφή είναι ανά διάστημα (from, to] και όχι ανά λιμάνι (fetchWeatherReport(portCode) της
 * αναφοράς), επειδή οι πραγματικοί πάροχοι επιστρέφουν τα δελτία όλων των λιμανιών ανά διάστημα.
 */
public interface IWeatherService {
    record Result(List<WeatherBulletin> bulletins, List<String> rejected) { }
    Result fetchBulletins(LocalDateTime from, LocalDateTime to) throws ServiceUnavailableException;
    String providerName();
}
