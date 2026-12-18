package gr.tuc.tuclines.integration;

import java.util.List;
import java.util.Map;

/** Ρυθμίσεις ομάδας στον mock server: σενάριο, ημέρα D+0, καθαρή εκτέλεση. */
public class TeamService {
    private final MockGateway gateway;
    public TeamService(MockGateway gateway) { this.gateway = gateway; }

    public Map<String, Object> team() throws ServiceUnavailableException {
        return gateway.call("getTeam", c -> c.getTeam(), MockGateway.jsonWith("team"));
    }
    @SuppressWarnings("unchecked")
    public List<Object> scenarios() throws ServiceUnavailableException {
        return gateway.call("getScenarios", c -> c.getScenarios(), body -> {
            Object o = gr.tuc.plh302.mock.SimpleJson.parse(body);
            if (o instanceof List) return (List<Object>) o;
            if (o instanceof Map<?, ?> m && m.get("scenarios") instanceof List<?> l) return (List<Object>) l;
            throw new IllegalArgumentException("μη αναμενόμενη μορφή σεναρίων");
        });
    }
    public Map<String, Object> setSession(String scenario, String anchor) throws ServiceUnavailableException {
        return gateway.call("setSession", c -> c.setSession(scenario, anchor), MockGateway.jsonWith("team"));
    }
    public Map<String, Object> resetRun() throws ServiceUnavailableException {
        return gateway.call("resetRun", c -> c.resetRun(), MockGateway.jsonWith("team"));
    }
}
