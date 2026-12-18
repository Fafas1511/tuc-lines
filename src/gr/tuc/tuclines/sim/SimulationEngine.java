package gr.tuc.tuclines.sim;

import gr.tuc.plh302.mock.SimpleJson;
import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.dao.Json;
import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.integration.IAgencyService;
import gr.tuc.tuclines.integration.IWeatherService;
import gr.tuc.tuclines.integration.ServiceUnavailableException;
import gr.tuc.tuclines.model.AgencyRequest;
import gr.tuc.tuclines.model.SalesEvent;
import gr.tuc.tuclines.service.SalesEventRecorder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * [PATTERN: Singleton] Το μοναδικό ρολόι του συστήματος και ο έλεγχος της προσομοίωσης (FR-SIM-01..04).
 * Όλο το σύστημα ρωτά «τι ώρα είναι» μέσω του {@link TimeSource} που υλοποιεί – δύο ρολόγια θα έδιναν ασυνεπείς
 * λήξεις κρατήσεων και καταστάσεις δρομολογίων.
 *
 * Λειτουργίες:
 *  - LIVE: η εικονική ώρα κυλά με τον πραγματικό ρυθμό· κάθε 30'' τρέχουν οι τοπικές αυτόματες λειτουργίες.
 *  - RUNNING / PAUSED: προσομοίωση ανά ώρα από start έως end, στο παρασκήνιο (η GUI μένει διαθέσιμη).
 *  - FINISHED: το ρολόι μένει στο τέλος της προσομοίωσης μέχρι ο διαχειριστής να συνεχίσει σε LIVE.
 *
 * ΣΕΙΡΑ ΕΚΤΕΛΕΣΗΣ ΚΑΘΕ ΩΡΙΑΙΟΥ ΒΗΜΑΤΟΣ (ορίζεται ρητά για επαναλήψιμα αποτελέσματα):
 *   Α. ΛΗΨΗ (δίκτυο, εκτός κλειδώματος)   t = τρέχουσα ώρα + 1h
 *      1. Δελτία καιρού για (lastWeather, t] από τον ενεργό πάροχο
 *      2. Αιτήματα πρακτορείων για (lastAgency, t]
 *   Β. ΤΟΠΙΚΗ ΕΠΕΞΕΡΓΑΣΙΑ (κάθε ενέργεια ατομική)
 *      3. Το ρολόι πάει στο t
 *      4. Αποθήκευση νέων δελτίων (dedup/έλεγχος/supersedes) – το lastWeather προχωρά μόνο αν η λήψη πέτυχε
 *      5. Πολιτική καιρού στα δρομολόγια 48 ωρών → καθυστερήσεις / ακυρώσεις με πλήρη επιστροφή
 *      6. Χρονικά γεγονότα δρομολογίων: άνοιγμα check-in (+υπενθυμίσεις), κλείσιμο, αναχωρήσεις (no-show), ολοκληρώσεις
 *      7. Λήξη προσωρινών δεσμεύσεων (πελατών & πρακτορείων) και κανόνας κατάχρησης
 *      8. Αποθήκευση νέων αιτημάτων πρακτορείων (dedup) – το lastAgency προχωρά μόνο αν η λήψη πέτυχε
 *      9. Επεξεργασία εκκρεμών αιτημάτων με τη σειρά της πολιτικής προτεραιότητας
 *   Γ. ΑΠΟΣΤΟΛΗ
 *     10. postResults για όλα τα αποτελέσματα που δεν έχουν σταλεί
 *     11. postSalesEvents για όλες τις δηλώσεις που δεν έχουν σταλεί (ό,τι αποτύχει ξαναστέλνεται στο επόμενο βήμα)
 *     12. Έλεγχος εκκρεμών πληρωμών IRIS (polling) – έγκριση → επιβεβαίωση, απόρριψη/λήξη → αποδέσμευση με τη λήξη της κράτησης
 *     13. Εκτέλεση οφειλόμενων επιστροφών στους παρόχους πληρωμών (ακυρώσεις του βήματος, ή όσες απέτυχαν πριν)
 */
public final class SimulationEngine implements TimeSource {
    public enum Mode { LIVE, RUNNING, PAUSED, FINISHED }
    private static final SimulationEngine instance = new SimulationEngine();
    private static final DateTimeFormatter F = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final int MAX_WINDOW_HOURS = 336;

    private volatile LocalDateTime virtualClock = LocalDateTime.now().withSecond(0).withNano(0);
    private volatile long liveBaseWallMillis = System.currentTimeMillis();
    private volatile Mode mode = Mode.LIVE;
    private volatile boolean isRunning, isPaused;
    private LocalDateTime simStart, simEnd, lastWeatherFetch, lastAgencyFetch;
    private volatile int stepDelayMillis = 1500;
    private boolean weatherOutageReported;
    private AppServices services;
    private Path stateFile;
    private Thread worker;
    private final Object pauseLock = new Object();
    private final ScheduledExecutorService liveTicker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "live-clock");
        t.setDaemon(true);
        return t;
    });

    private SimulationEngine() { }

    public static SimulationEngine getInstance() { return instance; }

    public synchronized void configure(AppServices services, Path stateFile) {
        this.services = services;
        this.stateFile = stateFile;
        loadState();
        liveTicker.scheduleAtFixedRate(this::liveTick, 5, 30, TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------------ Ρολόι
    @Override public LocalDateTime now() {
        if (mode == Mode.LIVE) return virtualClock.plusNanos((System.currentTimeMillis() - liveBaseWallMillis) * 1_000_000L).withNano(0);
        return virtualClock;
    }
    public Mode getMode() { return mode; }
    public boolean isRunning() { return isRunning; }
    public boolean isPaused() { return isPaused; }
    public LocalDateTime getSimStart() { return simStart; }
    public LocalDateTime getSimEnd() { return simEnd; }
    public LocalDateTime getLastWeatherFetch() { return lastWeatherFetch; }
    public LocalDateTime getLastAgencyFetch() { return lastAgencyFetch; }
    public int getStepDelayMillis() { return stepDelayMillis; }
    public void setStepDelayMillis(int ms) { stepDelayMillis = Math.max(0, ms); }

    /** Ορισμός ώρας συστήματος (μόνο εκτός προσομοίωσης). */
    public synchronized void setClock(LocalDateTime t) {
        if (isRunning) throw new IllegalStateException("Η προσομοίωση εκτελείται");
        virtualClock = t.withSecond(0).withNano(0);
        liveBaseWallMillis = System.currentTimeMillis();
        mode = Mode.LIVE;
        saveState();
        publish(DomainEvent.Type.DATA_CHANGED, "Ώρα συστήματος: " + F.format(virtualClock));
    }
    /** Πάγωμα του ρολογιού σε συγκεκριμένη ώρα (επίδειξη/αυτόματοι έλεγχοι). */
    public synchronized void freezeAt(LocalDateTime t) {
        if (isRunning) throw new IllegalStateException("Η προσομοίωση εκτελείται");
        virtualClock = t.withSecond(0).withNano(0);
        mode = Mode.FINISHED;
        saveState();
    }
    /** Συνέχεια σε πραγματικό ρυθμό από την τρέχουσα εικονική ώρα. */
    public synchronized void goLive() {
        if (isRunning) throw new IllegalStateException("Σταματήστε πρώτα την προσομοίωση");
        virtualClock = now();
        liveBaseWallMillis = System.currentTimeMillis();
        mode = Mode.LIVE;
        saveState();
    }

    // ------------------------------------------------------------------ Έλεγχος (UC-20)
    /** Έναρξη: αντίγραφο ασφαλείας δεδομένων (απομόνωση, FR-SIM-04), παραγωγή δρομολογίων διαστήματος, εκκίνηση νήματος. */
    public synchronized void start(LocalDateTime from, LocalDateTime to) {
        if (isRunning) throw new IllegalStateException("Η προσομοίωση εκτελείται ήδη");
        if (!to.isAfter(from)) throw new IllegalArgumentException("Η λήξη πρέπει να είναι μετά την έναρξη");
        Path backup = backupData();
        simStart = from.withMinute(0).withSecond(0).withNano(0);
        simEnd = to.withMinute(0).withSecond(0).withNano(0);
        virtualClock = simStart;
        lastWeatherFetch = simStart;
        lastAgencyFetch = simStart;
        weatherOutageReported = false;
        int created = services.admin.generateTrips(simStart.toLocalDate(), simEnd.toLocalDate().plusDays(14), null);
        log("▶ Έναρξη προσομοίωσης " + F.format(simStart) + " → " + F.format(simEnd)
                + " (αντίγραφο δεδομένων: " + backup.getFileName() + ", νέα δρομολόγια: " + created + ")");
        mode = Mode.RUNNING;
        isRunning = true;
        isPaused = false;
        saveState();
        worker = new Thread(this::runLoop, "simulation");
        worker.setDaemon(true);
        worker.start();
    }
    public void pause() {
        if (!isRunning) return;
        isPaused = true;
        mode = Mode.PAUSED;
        saveState();
        log("⏸ Παύση στις " + F.format(virtualClock));
    }
    public void resume() {
        if (!isRunning) {
            if (mode == Mode.PAUSED && simEnd != null && virtualClock.isBefore(simEnd)) {   // συνέχεια μετά από επανεκκίνηση εφαρμογής
                isRunning = true;
                worker = new Thread(this::runLoop, "simulation");
                worker.setDaemon(true);
                worker.start();
            } else return;
        }
        isPaused = false;
        mode = Mode.RUNNING;
        saveState();
        synchronized (pauseLock) { pauseLock.notifyAll(); }
        log("▶ Συνέχεια από " + F.format(virtualClock));
    }
    public void stop() {
        boolean was = isRunning;
        isRunning = false;
        isPaused = false;
        synchronized (pauseLock) { pauseLock.notifyAll(); }
        if (worker != null) try { worker.join(5000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        if (was || mode == Mode.PAUSED) {
            mode = Mode.FINISHED;
            saveState();
            log("■ Τέλος προσομοίωσης στις " + F.format(virtualClock));
        }
    }
    /** Ένα βήμα με το χέρι (σε παύση ή εκτός προσομοίωσης). */
    public void stepOnce() {
        if (isRunning && !isPaused) throw new IllegalStateException("Πατήστε πρώτα Παύση");
        if (mode == Mode.LIVE || mode == Mode.FINISHED) {
            virtualClock = now().withMinute(0);
            if (lastWeatherFetch == null || lastWeatherFetch.isAfter(virtualClock)) lastWeatherFetch = virtualClock;
            if (lastAgencyFetch == null || lastAgencyFetch.isAfter(virtualClock)) lastAgencyFetch = virtualClock;
            mode = Mode.PAUSED;
        }
        executeHourlyStep();
    }

    private void runLoop() {
        try {
            while (isRunning && virtualClock.isBefore(simEnd)) {
                synchronized (pauseLock) {
                    while (isPaused && isRunning) pauseLock.wait();
                }
                if (!isRunning) break;
                long t0 = System.currentTimeMillis();
                executeHourlyStep();
                long sleep = stepDelayMillis - (System.currentTimeMillis() - t0);
                if (sleep > 0) Thread.sleep(sleep);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log("✖ Σφάλμα προσομοίωσης: " + e);
            e.printStackTrace();
        }
        if (isRunning && !virtualClock.isBefore(simEnd)) {
            isRunning = false;
            mode = Mode.FINISHED;
            saveState();
            log("■ Η προσομοίωση ολοκληρώθηκε στις " + F.format(virtualClock));
        }
    }

    // ------------------------------------------------------------------ Βήμα
    public synchronized void executeHourlyStep() {
        LocalDateTime t = virtualClock.plusHours(1);
        log("── Βήμα " + F.format(t) + " ──");
        // Α. ΛΗΨΗ
        IWeatherService ws = services.weatherService();
        LocalDateTime wFrom = window(lastWeatherFetch, t, "καιρού");
        IWeatherService.Result weather = null;
        try {
            weather = ws.fetchBulletins(wFrom, t);
            if (weatherOutageReported) log("Η υπηρεσία καιρού επανήλθε");
            weatherOutageReported = false;
        } catch (ServiceUnavailableException e) {
            log("⚠ Καιρός (" + ws.providerName() + "): " + e.getMessage() + " – ισχύουν τα τελευταία γνωστά δελτία");
            if (!weatherOutageReported) {
                weatherOutageReported = true;
                services.ctx.db.tx(() -> services.ctx.publish(DomainEvent.of(DomainEvent.Type.ADMIN_ALERT, null, null,
                        "Διακοπή υπηρεσίας καιρού (" + ws.providerName() + "): " + e.getMessage() + ". Ισχύουν τα τελευταία έγκυρα δελτία (FR-WTH-03).")));
            }
        }
        LocalDateTime aFrom = window(lastAgencyFetch, t, "πρακτορείων");
        IAgencyService.Fetch agency = null;
        try {
            agency = services.agencyService.fetchRequests(aFrom, t);
        } catch (ServiceUnavailableException e) {
            log("⚠ Agency Service: " + e.getMessage() + " – τα αιτήματα θα ζητηθούν ξανά στο επόμενο βήμα");
        }
        // Β. ΤΟΠΙΚΗ ΕΠΕΞΕΡΓΑΣΙΑ
        virtualClock = t;
        if (weather != null) {
            IWeatherService.Result w = weather;
            List<String> l = services.ctx.db.tx(() -> services.weather.ingest(new ArrayList<>(w.bulletins())));
            l.forEach(this::log);
            w.rejected().forEach(x -> log("Απορρίφθηκε δελτίο " + x));
            lastWeatherFetch = t;
        }
        services.ctx.db.tx(() -> services.weather.evaluate(t)).forEach(this::log);
        services.ctx.db.tx(() -> services.ops.advanceLifecycle(t)).forEach(x -> log("Δρομολόγιο " + x));
        int expired = services.ctx.db.tx(() -> services.ops.expireHolds(t));
        if (expired > 0) log("Έληξαν " + expired + " προσωρινές δεσμεύσεις");
        if (agency != null) {
            List<AgencyRequest> fresh = services.agencyRequests.ingest(agency.requests());
            if (!fresh.isEmpty() || agency.malformed() > 0)
                log("Πρακτορεία: " + fresh.size() + " νέα αιτήματα" + (agency.malformed() > 0 ? ", " + agency.malformed() + " κακοσχηματισμένα (καταγράφηκαν μόνο)" : ""));
            lastAgencyFetch = t;
        }
        for (AgencyRequest r : services.agencyRequests.processPending())
            log("  " + r.getRequestId() + " " + r.getRequestType() + " " + r.getAgencyCode() + " → " + (Boolean.TRUE.equals(services.ctx.db.read(() ->
                    services.ctx.db.agencyRequests.find(r.getRequestId()).map(AgencyRequest::getApproved).orElse(false))) ? "ACCEPTED" : "REJECTED")
                    + reasonOf(r.getRequestId()));
        // Γ. ΑΠΟΣΤΟΛΗ
        sendResults();
        sendSalesEvents();
        settlePayments();
        saveState();
        publish(DomainEvent.Type.DATA_CHANGED, null);
    }

    private String reasonOf(String id) {
        String r = services.ctx.db.read(() -> services.ctx.db.agencyRequests.find(id).map(AgencyRequest::getRejectionReason).orElse(null));
        return r == null ? "" : " (" + r + ")";
    }

    /** Παράθυρο (from, t]: from = τελευταία επιτυχής λήψη, με όριο 336 ώρες. */
    private LocalDateTime window(LocalDateTime last, LocalDateTime t, String what) {
        LocalDateTime from = last == null ? t.minusHours(1) : last;
        if (Duration.between(from, t).toHours() > MAX_WINDOW_HOURS) {
            log("⚠ Το διάστημα λήψης " + what + " υπερβαίνει τις 336 ώρες – περιορίζεται");
            from = t.minusHours(MAX_WINDOW_HOURS);
        }
        return from;
    }

    private void sendResults() {
        List<AgencyRequest> unsent = services.agencyRequests.unsentResults();
        if (unsent.isEmpty()) return;
        List<Map<String, Object>> results = new ArrayList<>();
        for (AgencyRequest r : unsent) results.add(SimpleJson.parseObject(r.getResultJson()));
        try {
            IAgencyService.PostReply reply = services.agencyService.postResults(results);
            services.ctx.db.tx(() -> {
                for (AgencyRequest r : unsent) {
                    if (reply.unknownIds().contains(r.getRequestId())) log("⚠ Το Agency Service δεν αναγνώρισε το αίτημα " + r.getRequestId());
                    services.ctx.db.agencyRequests.find(r.getRequestId()).ifPresent(x -> { x.setResultPosted(true); services.ctx.db.agencyRequests.save(x); });
                }
            });
            log("Στάλθηκαν " + reply.stored() + "/" + results.size() + " αποτελέσματα πρακτορείων" + (reply.errors().isEmpty() ? "" : " – σφάλματα: " + reply.errors()));
        } catch (ServiceUnavailableException e) {
            log("⚠ postResults: " + e.getMessage() + " – " + results.size() + " αποτελέσματα παραμένουν εκκρεμή");
        }
    }

    private void sendSalesEvents() {
        List<SalesEvent> unsent = services.ctx.db.read(() -> services.ctx.db.salesEvents.findWhere(e -> !e.isPosted()).stream()
                .sorted(Comparator.comparing(SalesEvent::getOccurredAt).thenComparing(SalesEvent::getEventId)).toList());
        if (unsent.isEmpty()) return;
        List<Map<String, Object>> events = new ArrayList<>();
        for (SalesEvent e : unsent) events.add(SalesEventRecorder.toJson(e));
        try {
            IAgencyService.PostReply reply = services.agencyService.postSalesEvents(events);
            services.ctx.db.tx(() -> {
                for (SalesEvent e : unsent) { e.setPosted(true); services.ctx.db.salesEvents.save(e); }
            });
            log("Δηλώσεις πωλήσεων: " + reply.stored() + " αποθηκεύτηκαν" + (reply.unknownIds().isEmpty() ? "" : ", άγνωστα δρομολόγια: " + reply.unknownIds()));
        } catch (ServiceUnavailableException e) {
            log("⚠ postSalesEvents: " + e.getMessage() + " – θα ξανασταλούν");
        }
    }

    private void settlePayments() {
        int iris = services.payments.pollAllPending();
        if (iris > 0) log("Πληρωμές IRIS που κρίθηκαν: " + iris);
        int refunds = services.payments.settleAllRefunds();
        if (refunds > 0) log("Επιστροφές χρημάτων που εκτελέστηκαν: " + refunds);
    }

    // ------------------------------------------------------------------ LIVE
    private void liveTick() {
        if (mode != Mode.LIVE || services == null) return;
        try {
            LocalDateTime t = now();
            int expired = services.ctx.db.tx(() -> services.ops.expireHolds(t));
            List<String> changes = services.ctx.db.tx(() -> services.ops.advanceLifecycle(t));
            int paid = services.payments.pollAllPending() + services.payments.settleAllRefunds();
            if (expired > 0 || !changes.isEmpty() || paid > 0) publish(DomainEvent.Type.DATA_CHANGED, null);
        } catch (RuntimeException e) {
            System.err.println("live tick: " + e);
        }
    }

    // ------------------------------------------------------------------ Απομόνωση & κατάσταση
    /** Αντίγραφο ασφαλείας του φακέλου δεδομένων πριν την προσομοίωση· επαναφέρεται από τον διαχειριστή. */
    private Path backupData() {
        Path data = services.ctx.db.getDir();
        Path dest = data.resolveSibling("backups").resolve("pre-sim-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        try {
            Files.createDirectories(dest);
            try (Stream<Path> s = Files.list(data)) {
                for (Path p : s.filter(Files::isRegularFile).toList()) Files.copy(p, dest.resolve(p.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Αποτυχία αντιγράφου ασφαλείας: " + e.getMessage());
        }
        return dest;
    }

    private void saveState() {
        if (stateFile == null) return;
        Map<String, Object> m = Json.obj();
        m.put("mode", mode.name());
        m.put("clock", now().toString());
        m.put("simStart", Json.s(simStart)); m.put("simEnd", Json.s(simEnd));
        m.put("lastWeatherFetch", Json.s(lastWeatherFetch)); m.put("lastAgencyFetch", Json.s(lastAgencyFetch));
        m.put("stepDelayMillis", stepDelayMillis);
        try {
            Files.createDirectories(stateFile.getParent());
            Files.writeString(stateFile, SimpleJson.write(m), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("sim state: " + e);
        }
    }
    private void loadState() {
        if (stateFile == null || !Files.exists(stateFile)) return;
        try {
            Map<String, Object> m = SimpleJson.parseObject(Files.readString(stateFile, StandardCharsets.UTF_8));
            Mode saved = Mode.valueOf(Json.str(m, "mode"));
            virtualClock = Json.dt(m, "clock");
            liveBaseWallMillis = System.currentTimeMillis();
            simStart = Json.dt(m, "simStart"); simEnd = Json.dt(m, "simEnd");
            lastWeatherFetch = Json.dt(m, "lastWeatherFetch"); lastAgencyFetch = Json.dt(m, "lastAgencyFetch");
            stepDelayMillis = Json.integer(m, "stepDelayMillis", stepDelayMillis);
            mode = saved == Mode.RUNNING ? Mode.PAUSED : saved;    // μετά από επανεκκίνηση: σε παύση
        } catch (IOException | RuntimeException e) {
            System.err.println("sim state: " + e);
        }
    }

    private void log(String msg) { publish(DomainEvent.Type.SIMULATION_LOG, msg); }
    private void publish(DomainEvent.Type type, String msg) {
        if (services != null) services.ctx.events.publish(DomainEvent.of(type, null, null, msg));
    }
}
