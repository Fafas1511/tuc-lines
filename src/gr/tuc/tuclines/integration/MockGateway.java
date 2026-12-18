package gr.tuc.tuclines.integration;

import gr.tuc.plh302.mock.MockServerClient;
import gr.tuc.plh302.mock.MockServerException;
import gr.tuc.plh302.mock.SimpleJson;
import gr.tuc.tuclines.config.AppSettings;

import java.util.Map;
import java.util.function.Function;

/**
 * Το ΜΟΝΑΔΙΚΟ σημείο του κώδικα που χρησιμοποιεί τον {@link MockServerClient} (adaptee όλων των adapters).
 * Υλοποιεί τους κανόνες του οδηγού: περιορισμένες επαναλήψεις μόνο για προσωρινά σφάλματα (timeout, 5xx, 408,
 * 429) και για άκυρο σώμα· το parsing και ο έλεγχος δομής γίνονται ΜΕΣΑ στην επανάληψη, ώστε μια κομμένη
 * απάντηση να μην επεξεργαστεί ποτέ μερικώς. Σφάλματα 4xx δεν επαναλαμβάνονται.
 */
public class MockGateway {
    @FunctionalInterface
    public interface Call { String run(MockServerClient c) throws MockServerException; }

    private final AppSettings settings;
    private MockServerClient client;

    public MockGateway(AppSettings settings) {
        this.settings = settings;
        this.client = new MockServerClient(settings.serverUrl(), settings.apiKey(), settings.timeoutSeconds());
    }

    public boolean hasApiKey() { return settings.hasApiKey(); }

    /** Κλήση με επαναλήψεις· το validator μετατρέπει/ελέγχει το σώμα και πετά IllegalArgumentException αν είναι άκυρο. */
    public <T> T call(String what, Call call, Function<String, T> validator) throws ServiceUnavailableException {
        int max = Math.max(1, settings.maxAttempts());
        String last = "";
        for (int attempt = 1; attempt <= max; attempt++) {
            try {
                return validator.apply(call.run(client));
            } catch (MockServerException e) {
                last = "HTTP " + e.getStatus() + (e.getBody() == null ? "" : " " + abbreviate(e.getBody()));
                if (!e.isTransient()) throw new ServiceUnavailableException(what + ": " + last, false, e.getStatus(), e.getBody());
            } catch (IllegalArgumentException | ClassCastException e) {
                last = "άκυρη απάντηση (" + e.getMessage() + ")";
            }
            if (attempt < max) sleepQuietly(300L * attempt);
        }
        throw new ServiceUnavailableException(what + ": απέτυχε μετά από " + max + " προσπάθειες – " + last, true);
    }

    /** Βοηθητικό: JSON αντικείμενο που πρέπει να περιέχει τα δοσμένα κλειδιά. */
    public static Function<String, Map<String, Object>> jsonWith(String... keys) {
        return body -> {
            Map<String, Object> m = SimpleJson.parseObject(body);
            for (String k : keys) if (!m.containsKey(k)) throw new IllegalArgumentException("λείπει το '" + k + "'");
            return m;
        };
    }

    private static String abbreviate(String s) { return s.length() > 200 ? s.substring(0, 200) + "…" : s; }
    private static void sleepQuietly(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
