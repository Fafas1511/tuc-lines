package gr.tuc.tuclines.model;

import java.time.LocalDateTime;

/** «entity» Δελτίο καιρού, ανεξάρτητο από τον πάροχο (MeteoSub Pro ή ΕΜΥ). Αντιστοιχεί στο WeatherReport του domain model. */
public class WeatherBulletin {
    public enum Kind { DEPARTURE_BAN, WIND_FORECAST }

    private final String bulletinId, portCode, supersedes, provider;
    private final LocalDateTime issuedAt, validFrom, validTo, fetchedAt;
    private final Kind kind;
    private final Integer windBft;
    private boolean superseded;

    public WeatherBulletin(String bulletinId, String portCode, LocalDateTime issuedAt, Kind kind, LocalDateTime validFrom,
                           LocalDateTime validTo, Integer windBft, String supersedes, String provider, LocalDateTime fetchedAt) {
        this.bulletinId = bulletinId; this.portCode = portCode; this.issuedAt = issuedAt; this.kind = kind; this.validFrom = validFrom;
        this.validTo = validTo; this.windBft = windBft; this.supersedes = supersedes; this.provider = provider; this.fetchedAt = fetchedAt;
    }
    public boolean covers(LocalDateTime t) { return !t.isBefore(validFrom) && t.isBefore(validTo); }
    public String getBulletinId() { return bulletinId; }
    public String getPortCode() { return portCode; }
    public LocalDateTime getIssuedAt() { return issuedAt; }
    public Kind getKind() { return kind; }
    public LocalDateTime getValidFrom() { return validFrom; }
    public LocalDateTime getValidTo() { return validTo; }
    public Integer getWindBft() { return windBft; }
    public String getSupersedes() { return supersedes; }
    public String getProvider() { return provider; }
    public LocalDateTime getFetchedAt() { return fetchedAt; }
    public boolean isSuperseded() { return superseded; }
    public void setSuperseded(boolean s) { superseded = s; }
}
