package gr.tuc.tuclines.integration;

import gr.tuc.tuclines.dao.Json;
import gr.tuc.tuclines.model.WeatherBulletin;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** [PATTERN: Object Adapter – Adapter] Σημερινός πάροχος (MeteoSub Pro): JSON, snake_case, ISO ώρες. */
public class MeteoSubWeatherAdapter implements IWeatherService {
    private final MockGateway gateway;   // adaptee (μέσω του μοναδικού σημείου επικοινωνίας)

    public MeteoSubWeatherAdapter(MockGateway gateway) { this.gateway = gateway; }

    @Override public String providerName() { return "MeteoSub Pro"; }

    @Override public Result fetchBulletins(LocalDateTime from, LocalDateTime to) throws ServiceUnavailableException {
        Map<String, Object> page = gateway.call("MeteoSub getMeteoBulletins",
                c -> c.getMeteoBulletins(AgencyServiceAdapter.iso(from), AgencyServiceAdapter.iso(to)), MockGateway.jsonWith("bulletins"));
        if (!(page.get("bulletins") instanceof List)) throw new ServiceUnavailableException("MeteoSub: το 'bulletins' δεν είναι λίστα", true);
        List<WeatherBulletin> ok = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        for (Map<String, Object> b : Json.list(page, "bulletins")) {
            try {
                ok.add(new WeatherBulletin(req(b, "bulletin_id"), req(b, "port_code"), Json.dt(b, "issued_at"),
                        WeatherBulletin.Kind.valueOf(req(b, "kind")), Json.dt(b, "valid_from"), Json.dt(b, "valid_to"),
                        Json.integerOrNull(b, "wind_bft"), blankToNull(Json.str(b, "supersedes")), providerName(), to));
            } catch (RuntimeException e) {
                bad.add(String.valueOf(b.get("bulletin_id")) + ": " + e.getMessage());
            }
        }
        return new Result(ok, bad);
    }
    static String req(Map<String, Object> m, String k) {
        String v = Json.str(m, k);
        if (v == null || v.isBlank()) throw new IllegalArgumentException("λείπει " + k);
        return v;
    }
    static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }
}
