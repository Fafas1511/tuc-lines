package gr.tuc.tuclines.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Τεχνικές ρυθμίσεις εκτέλεσης από το config/app.properties (κλειδί ομάδας, διεύθυνση mock server, timeouts).
 * Το κλειδί δεν γράφεται ποτέ στον κώδικα· μπορεί επίσης να δοθεί με τη μεταβλητή περιβάλλοντος TUC_API_KEY.
 */
public final class AppSettings {
    private final Properties p = new Properties();

    public AppSettings(Path file) {
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
    public String apiKey() {
        String env = System.getenv("TUC_API_KEY");
        return env != null && !env.isBlank() ? env.trim() : p.getProperty("api.key", "").trim();
    }
    public String serverUrl() { return p.getProperty("server.url", "http://147.27.70.44:8000").trim(); }
    public int timeoutSeconds() { return Integer.parseInt(p.getProperty("server.timeoutSeconds", "10").trim()); }
    public int maxAttempts() { return Integer.parseInt(p.getProperty("server.maxAttempts", "3").trim()); }
    public Path dataDir() { return Path.of(p.getProperty("data.dir", "data/store").trim()); }
    public boolean hasApiKey() { return !apiKey().isEmpty(); }
}
