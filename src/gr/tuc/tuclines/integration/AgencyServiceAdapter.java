package gr.tuc.tuclines.integration;

import gr.tuc.plh302.mock.SimpleJson;
import gr.tuc.tuclines.dao.Json;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** [PATTERN: Object Adapter – Adapter] Προσαρμογή του Agency Service του mock server. */
public class AgencyServiceAdapter implements IAgencyService {
    private final MockGateway gateway;

    public AgencyServiceAdapter(MockGateway gateway) { this.gateway = gateway; }

    @Override public Fetch fetchRequests(LocalDateTime from, LocalDateTime to) throws ServiceUnavailableException {
        Map<String, Object> page = gateway.call("getAgencyRequests", c -> c.getAgencyRequests(iso(from), iso(to)), body -> {
            Map<String, Object> m = MockGateway.jsonWith("requests").apply(body);
            if (!(m.get("requests") instanceof List)) throw new IllegalArgumentException("το 'requests' δεν είναι λίστα");
            return m;
        });
        List<Map<String, Object>> ok = new ArrayList<>();
        int malformed = 0;
        for (Object o : (List<?>) page.get("requests")) {
            if (o instanceof Map<?, ?> m && m.get("requestId") != null && m.get("type") != null) {
                @SuppressWarnings("unchecked") Map<String, Object> r = (Map<String, Object>) m;
                ok.add(r);
            } else {
                malformed++;    // χωρίς requestId: καταγράφεται μόνο, δεν υποβάλλεται αποτέλεσμα
            }
        }
        return new Fetch(ok, malformed);
    }

    @Override public PostReply postResults(List<Map<String, Object>> results) throws ServiceUnavailableException {
        Map<String, Object> body = Json.obj();
        body.put("results", results);
        String json = SimpleJson.write(body);
        return reply(gateway.call("postResults", c -> c.postResults(json), MockGateway.jsonWith("stored")), "unknownRequestIds");
    }

    @Override public PostReply postSalesEvents(List<Map<String, Object>> events) throws ServiceUnavailableException {
        Map<String, Object> body = Json.obj();
        body.put("events", events);
        String json = SimpleJson.write(body);
        return reply(gateway.call("postSalesEvents", c -> c.postSalesEvents(json), MockGateway.jsonWith("stored")), "unknownSailing");
    }

    @Override public List<Map<String, Object>> timetable(String s, String e) throws ServiceUnavailableException {
        return Json.list(gateway.call("getTimetable", c -> c.getTimetable(s, e), MockGateway.jsonWith("sailings")), "sailings");
    }

    private static PostReply reply(Map<String, Object> m, String unknownKey) {
        List<String> unknown = new ArrayList<>(), errors = new ArrayList<>();
        if (m.get(unknownKey) instanceof List<?> l) for (Object o : l) unknown.add(String.valueOf(o));
        if (m.get("duplicates") instanceof List<?> l) for (Object o : l) errors.add("duplicate " + o);
        if (m.get("errors") instanceof List<?> l) for (Object o : l) errors.add(SimpleJson.write(o));
        return new PostReply(Json.integer(m, "stored", 0), unknown, errors);
    }
    static String iso(LocalDateTime t) { return t.withSecond(0).withNano(0).toString() + ":00"; }
}
