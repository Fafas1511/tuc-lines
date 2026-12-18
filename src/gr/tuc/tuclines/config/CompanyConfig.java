package gr.tuc.tuclines.config;

import gr.tuc.plh302.mock.SimpleJson;
import gr.tuc.tuclines.dao.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Map;

/**
 * [PATTERN: Singleton] Μοναδικό αντικείμενο καθολικών ρυθμίσεων/πολιτικών της εταιρείας.
 * Όλα τα τμήματα (κρατήσεις, πρακτορεία, καιρός, προσομοίωση) πρέπει να βλέπουν τις ίδιες τιμές· αλλαγή από
 * τον διαχειριστή ισχύει αμέσως παντού χωρίς αλλαγή κώδικα (FR-ADM-05, FR-WTH-04, FR-AGNC-10).
 */
public final class CompanyConfig {
    private static final CompanyConfig instance = new CompanyConfig();

    private Path file;
    // --- Απόθεμα & πωλήσεις (BR-03, BR-10, BR-11) ---
    private int portSafetyMarginPercent = 5;
    private int customerHoldMinutes = 15;
    private int agencyHoldHours = 24;
    private int agencyHoldEndsBeforeDepartureHours = 6;
    private int salesCloseMinutes = 15;
    private int checkInOpensHours = 3;
    private int checkInClosesMinutes = 30;
    private int maxExpiredHoldsPer24h = 5;
    // --- Τιμολόγηση (BR-04, BR-05) ---
    private BigDecimal serviceFee = new BigDecimal("1.50");
    private MonthDay highSeasonStart = MonthDay.of(6, 1), highSeasonEnd = MonthDay.of(9, 30);
    // --- Καιρός (BR-09) ---
    private int highSpeedMaxBeaufort = 7;
    private int conventionalWarnBeaufort = 8;
    private int maxDelayHours = 3;
    private int freeCancellationDelayMinutes = 90;
    private String weatherProvider = "METEOSUB";
    private String weatherPolicy = "DELAY_THEN_CANCEL";
    // --- Πρακτορεία (BR-08) ---
    private String agencyPriorityRule = "FIFO";
    // --- Επιστροφές (BR-07) ---
    private String refundPolicy = "STANDARD";
    // --- Πάροχος πληρωμών καρτών (PELAGOS ή ERMIS)· το IRIS γίνεται πάντα από πάροχο που το υποστηρίζει ---
    private String cardPaymentProvider = "PELAGOS";
    // --- Διάθεση 4κλινης ανά κρεβάτι (ίδιο φύλο) Ιούλιο–Αύγουστο (FR-ADM-07) ---
    private boolean bedSaleEnabled = false;

    private CompanyConfig() { }

    public static CompanyConfig getInstance() { return instance; }

    public synchronized void load(Path f) {
        this.file = f;
        if (!Files.exists(f)) return;
        try {
            Map<String, Object> m = SimpleJson.parseObject(Files.readString(f, StandardCharsets.UTF_8));
            portSafetyMarginPercent = Json.integer(m, "portSafetyMarginPercent", portSafetyMarginPercent);
            customerHoldMinutes = Json.integer(m, "customerHoldMinutes", customerHoldMinutes);
            agencyHoldHours = Json.integer(m, "agencyHoldHours", agencyHoldHours);
            agencyHoldEndsBeforeDepartureHours = Json.integer(m, "agencyHoldEndsBeforeDepartureHours", agencyHoldEndsBeforeDepartureHours);
            salesCloseMinutes = Json.integer(m, "salesCloseMinutes", salesCloseMinutes);
            checkInOpensHours = Json.integer(m, "checkInOpensHours", checkInOpensHours);
            checkInClosesMinutes = Json.integer(m, "checkInClosesMinutes", checkInClosesMinutes);
            maxExpiredHoldsPer24h = Json.integer(m, "maxExpiredHoldsPer24h", maxExpiredHoldsPer24h);
            if (m.get("serviceFee") != null) serviceFee = Json.dec(m, "serviceFee");
            if (m.get("highSeasonStart") != null) highSeasonStart = MonthDay.parse(Json.str(m, "highSeasonStart"));
            if (m.get("highSeasonEnd") != null) highSeasonEnd = MonthDay.parse(Json.str(m, "highSeasonEnd"));
            highSpeedMaxBeaufort = Json.integer(m, "highSpeedMaxBeaufort", highSpeedMaxBeaufort);
            conventionalWarnBeaufort = Json.integer(m, "conventionalWarnBeaufort", conventionalWarnBeaufort);
            maxDelayHours = Json.integer(m, "maxDelayHours", maxDelayHours);
            freeCancellationDelayMinutes = Json.integer(m, "freeCancellationDelayMinutes", freeCancellationDelayMinutes);
            if (m.get("weatherProvider") != null) weatherProvider = Json.str(m, "weatherProvider");
            if (m.get("weatherPolicy") != null) weatherPolicy = Json.str(m, "weatherPolicy");
            if (m.get("agencyPriorityRule") != null) agencyPriorityRule = Json.str(m, "agencyPriorityRule");
            if (m.get("refundPolicy") != null) refundPolicy = Json.str(m, "refundPolicy");
            if (m.get("cardPaymentProvider") != null) cardPaymentProvider = Json.str(m, "cardPaymentProvider");
            bedSaleEnabled = Json.bool(m, "bedSaleEnabled");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public synchronized void save() {
        if (file == null) return;
        Map<String, Object> m = Json.obj();
        m.put("portSafetyMarginPercent", portSafetyMarginPercent);
        m.put("customerHoldMinutes", customerHoldMinutes);
        m.put("agencyHoldHours", agencyHoldHours);
        m.put("agencyHoldEndsBeforeDepartureHours", agencyHoldEndsBeforeDepartureHours);
        m.put("salesCloseMinutes", salesCloseMinutes);
        m.put("checkInOpensHours", checkInOpensHours);
        m.put("checkInClosesMinutes", checkInClosesMinutes);
        m.put("maxExpiredHoldsPer24h", maxExpiredHoldsPer24h);
        m.put("serviceFee", serviceFee.toPlainString());
        m.put("highSeasonStart", highSeasonStart.toString());
        m.put("highSeasonEnd", highSeasonEnd.toString());
        m.put("highSpeedMaxBeaufort", highSpeedMaxBeaufort);
        m.put("conventionalWarnBeaufort", conventionalWarnBeaufort);
        m.put("maxDelayHours", maxDelayHours);
        m.put("freeCancellationDelayMinutes", freeCancellationDelayMinutes);
        m.put("weatherProvider", weatherProvider);
        m.put("weatherPolicy", weatherPolicy);
        m.put("agencyPriorityRule", agencyPriorityRule);
        m.put("refundPolicy", refundPolicy);
        m.put("cardPaymentProvider", cardPaymentProvider);
        m.put("bedSaleEnabled", bedSaleEnabled);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, SimpleJson.write(m), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public boolean isHighSeason(LocalDate d) {
        MonthDay md = MonthDay.from(d);
        return highSeasonStart.isBefore(highSeasonEnd)
                ? !md.isBefore(highSeasonStart) && !md.isAfter(highSeasonEnd)
                : !md.isBefore(highSeasonStart) || !md.isAfter(highSeasonEnd);
    }

    public synchronized int getPortSafetyMarginPercent() { return portSafetyMarginPercent; }
    public synchronized void setPortSafetyMarginPercent(int p) {
        if (p < 0 || p > 10) throw new IllegalArgumentException("Το όριο ασφαλείας λιμένα πρέπει να είναι 0%–10%");
        portSafetyMarginPercent = p;
    }
    public synchronized int getCustomerHoldMinutes() { return customerHoldMinutes; }
    public synchronized int getAgencyHoldHours() { return agencyHoldHours; }
    public synchronized int getAgencyHoldEndsBeforeDepartureHours() { return agencyHoldEndsBeforeDepartureHours; }
    public synchronized int getSalesCloseMinutes() { return salesCloseMinutes; }
    public synchronized int getCheckInOpensHours() { return checkInOpensHours; }
    public synchronized int getCheckInClosesMinutes() { return checkInClosesMinutes; }
    public synchronized int getMaxExpiredHoldsPer24h() { return maxExpiredHoldsPer24h; }
    public synchronized BigDecimal getServiceFee() { return serviceFee; }
    public synchronized void setServiceFee(BigDecimal f) { serviceFee = f; }
    public synchronized MonthDay getHighSeasonStart() { return highSeasonStart; }
    public synchronized MonthDay getHighSeasonEnd() { return highSeasonEnd; }
    public synchronized void setHighSeason(MonthDay s, MonthDay e) { highSeasonStart = s; highSeasonEnd = e; }
    public synchronized int getHighSpeedMaxBeaufort() { return highSpeedMaxBeaufort; }
    public synchronized void setHighSpeedMaxBeaufort(int b) { highSpeedMaxBeaufort = b; }
    public synchronized int getConventionalWarnBeaufort() { return conventionalWarnBeaufort; }
    public synchronized void setConventionalWarnBeaufort(int b) { conventionalWarnBeaufort = b; }
    public synchronized int getMaxDelayHours() { return maxDelayHours; }
    public synchronized void setMaxDelayHours(int h) { maxDelayHours = h; }
    public synchronized int getFreeCancellationDelayMinutes() { return freeCancellationDelayMinutes; }
    public synchronized String getWeatherProvider() { return weatherProvider; }
    public synchronized void setWeatherProvider(String p) { weatherProvider = p; }
    public synchronized String getWeatherPolicy() { return weatherPolicy; }
    public synchronized void setWeatherPolicy(String p) { weatherPolicy = p; }
    public synchronized String getAgencyPriorityRule() { return agencyPriorityRule; }
    public synchronized void setAgencyPriorityRule(String r) { agencyPriorityRule = r; }
    public synchronized String getRefundPolicy() { return refundPolicy; }
    public synchronized void setRefundPolicy(String r) { refundPolicy = r; }
    public synchronized String getCardPaymentProvider() { return cardPaymentProvider; }
    public synchronized void setCardPaymentProvider(String p) { cardPaymentProvider = p; }
    public synchronized boolean isBedSaleEnabled() { return bedSaleEnabled; }
    public synchronized void setBedSaleEnabled(boolean b) { bedSaleEnabled = b; }
}
