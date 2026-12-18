package gr.tuc.tuclines.dao;

import gr.tuc.plh302.mock.SimpleJson;
import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.model.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Σημείο πρόσβασης σε όλα τα DAO και μονάδα εργασίας (unit of work).
 *
 * Συνέπεια δεδομένων (ΜΛΑ-01, απαίτηση 7 της εκφώνησης): κάθε λειτουργία που διαβάζει-και-αλλάζει απόθεμα,
 * υπόλοιπα ή καταστάσεις εκτελείται μέσα σε {@link #tx}, κάτω από ένα κοινό κλείδωμα. Έτσι μια κράτηση από τη
 * GUI και ένα αίτημα πρακτορείου από την προσομοίωση δεν μπορούν να δουν/αλλάξουν το ίδιο δρομολόγιο ταυτόχρονα.
 * Αν η λειτουργία αποτύχει, τα τροποποιημένα DAO ξαναφορτώνονται από το δίσκο (rollback στην τελευταία
 * επιτυχημένη κατάσταση)· αν πετύχει, γράφονται στο δίσκο (commit).
 */
public class DataStore {
    private final Path dir;
    private final ReentrantLock lock = new ReentrantLock(true);

    public final JsonFileDao<Port> ports;
    public final JsonFileDao<Route> routes;
    public final JsonFileDao<TariffItem> tariffs;
    public final JsonFileDao<Ship> ships;
    public final JsonFileDao<ScheduleTemplate> templates;
    public final TripDao trips;
    public final BookingDao bookings;
    public final CustomerDao customers;
    public final JsonFileDao<StaffUser> staff;
    public final JsonFileDao<Agency> agencies;
    public final JsonFileDao<AgencyRequest> agencyRequests;
    public final JsonFileDao<PromoCode> promoCodes;
    public final AppendOnlyDao<FinancialTransaction> ledger;
    public final AppendOnlyDao<NotificationRecord> notifications;
    public final JsonFileDao<WeatherBulletin> bulletins;
    public final JsonFileDao<SalesEvent> salesEvents;
    private final List<JsonFileDao<?>> all = new ArrayList<>();
    private final Map<String, Long> sequences = new LinkedHashMap<>();

    public DataStore(Path dir) {
        this.dir = dir;
        ports = reg(new JsonFileDao<>(dir.resolve("ports.json"), Codecs.PORT));
        routes = reg(new JsonFileDao<>(dir.resolve("routes.json"), Codecs.ROUTE));
        tariffs = reg(new JsonFileDao<>(dir.resolve("tariffs.json"), Codecs.TARIFF));
        ships = reg(new JsonFileDao<>(dir.resolve("ships.json"), Codecs.SHIP));
        templates = reg(new JsonFileDao<>(dir.resolve("templates.json"), Codecs.TEMPLATE));
        trips = reg(new TripDao(dir.resolve("trips.json")));
        bookings = reg(new BookingDao(dir.resolve("bookings.json")));
        customers = reg(new CustomerDao(dir.resolve("customers.json")));
        staff = reg(new JsonFileDao<>(dir.resolve("staff.json"), Codecs.STAFF));
        agencies = reg(new JsonFileDao<>(dir.resolve("agencies.json"), Codecs.AGENCY));
        agencyRequests = reg(new JsonFileDao<>(dir.resolve("agency_requests.json"), Codecs.AGENCY_REQUEST));
        promoCodes = reg(new JsonFileDao<>(dir.resolve("promo_codes.json"), Codecs.PROMO));
        ledger = reg(new AppendOnlyDao<>(dir.resolve("ledger.json"), Codecs.TX));
        notifications = reg(new AppendOnlyDao<>(dir.resolve("notifications.json"), Codecs.NOTIFICATION));
        bulletins = reg(new JsonFileDao<>(dir.resolve("weather_bulletins.json"), Codecs.BULLETIN));
        salesEvents = reg(new JsonFileDao<>(dir.resolve("sales_events.json"), Codecs.SALES_EVENT));
        loadSequences();
        attachShipUnits();
        CompanyConfig.getInstance().load(dir.resolve("config.json"));
    }

    /** Σύνδεση κάθε δρομολογίου με τον χάρτη θέσεων/καμπινών του πλοίου του (κοινά, αμετάβλητα SeatUnit). */
    public void attachShipUnits() {
        for (Trip t : trips.findAll())
            ships.find(t.getShipCode()).ifPresent(s -> { t.getUnits().clear(); t.getUnits().addAll(s.getUnits()); });
    }

    private <D extends JsonFileDao<?>> D reg(D d) { all.add(d); return d; }

    public Path getDir() { return dir; }
    public boolean isEmpty() { return ports.count() == 0 && ships.count() == 0; }

    /** Εκτέλεση λειτουργίας ως ατομική συναλλαγή. Επανεισερχόμενη: εμφωλευμένες κλήσεις ανήκουν στην εξωτερική. */
    public <T> T tx(Supplier<T> work) {
        lock.lock();
        boolean outer = lock.getHoldCount() == 1;
        try {
            T result = work.get();
            if (outer) commit();
            return result;
        } catch (RuntimeException e) {
            if (outer) rollback();
            throw e;
        } finally {
            lock.unlock();
        }
    }
    public void tx(Runnable work) { tx(() -> { work.run(); return null; }); }

    /** Ανάγνωση με συνεπή εικόνα (κάτω από το ίδιο κλείδωμα). */
    public <T> T read(Supplier<T> query) {
        lock.lock();
        try { return query.get(); } finally { lock.unlock(); }
    }

    private void commit() {
        for (JsonFileDao<?> d : all) d.flush();
        saveSequences();
        CompanyConfig.getInstance().save();
    }
    private void rollback() {
        boolean reloadTrips = trips.isDirty() || ships.isDirty();
        for (JsonFileDao<?> d : all) if (d.isDirty()) d.load();
        if (reloadTrips) attachShipUnits();
        loadSequences();
    }

    /** Επόμενη τιμή μιας ακολουθίας (π.χ. αριθμοί συναλλαγών/ειδοποιήσεων) – ντετερμινιστικά για επαναλήψιμη προσομοίωση. */
    public long nextSeq(String name) { return sequences.merge(name, 1L, Long::sum); }

    private Path seqFile() { return dir.resolve("sequences.json"); }
    private void loadSequences() {
        sequences.clear();
        try {
            if (Files.exists(seqFile()))
                SimpleJson.parseObject(Files.readString(seqFile(), StandardCharsets.UTF_8)).forEach((k, v) -> sequences.put(k, ((Number) v).longValue()));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private void saveSequences() {
        try {
            Files.createDirectories(dir);
            Files.writeString(seqFile(), SimpleJson.write(sequences), StandardCharsets.UTF_8);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
}
