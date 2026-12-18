package gr.tuc.tuclines.app;

import gr.tuc.tuclines.config.AppSettings;
import gr.tuc.tuclines.dao.DataStore;
import gr.tuc.tuclines.event.EventBus;
import gr.tuc.tuclines.integration.EmailSmsGatewayAdapter;
import gr.tuc.tuclines.integration.MockGateway;
import gr.tuc.tuclines.integration.PaymentAdapterFactory;
import gr.tuc.tuclines.integration.ServiceUnavailableException;
import gr.tuc.tuclines.integration.external.ExternalMessagingAPI;
import gr.tuc.tuclines.service.LegacyImporter;
import gr.tuc.tuclines.service.ServiceContext;
import gr.tuc.tuclines.sim.SimulationEngine;

import java.nio.file.Path;

/** Συναρμολόγηση της εφαρμογής: ρυθμίσεις → αποθήκευση → υπηρεσίες → ρολόι → (πρώτη εκκίνηση) αρχικά δεδομένα. */
public final class Bootstrap {
    private Bootstrap() { }

    public static AppServices start(Path configFile) {
        AppSettings settings = new AppSettings(configFile);
        DataStore db = new DataStore(settings.dataDir());
        SimulationEngine engine = SimulationEngine.getInstance();
        MockGateway gateway = new MockGateway(settings);
        ServiceContext ctx = new ServiceContext(db, new EventBus(), engine, new PaymentAdapterFactory(gateway),
                new EmailSmsGatewayAdapter(new ExternalMessagingAPI(settings.dataDir().resolve("outbox.log"))));
        AppServices services = new AppServices(ctx, settings, gateway);
        engine.configure(services, settings.dataDir().resolve("sim_state.json"));
        if (db.isEmpty()) firstRun(services);
        return services;
    }

    /** Πρώτη εκκίνηση: εισαγωγή από τον mock server (ή από data/legacy αν δεν είναι διαθέσιμος) και δεδομένα επίδειξης. */
    static void firstRun(AppServices s) {
        LegacyImporter.Report report;
        try {
            report = new LegacyImporter(s.ctx).importAll(s.remoteLegacy());
            System.out.println("Εισαγωγή από τον mock server.");
        } catch (ServiceUnavailableException | RuntimeException e) {
            System.out.println("Mock server μη διαθέσιμος (" + e.getMessage() + ") – εισαγωγή από data/legacy.");
            try {
                report = new LegacyImporter(s.ctx).importAll(s.localLegacy(Path.of("data", "legacy")));
            } catch (ServiceUnavailableException ex) {
                throw new IllegalStateException("Δεν βρέθηκαν αρχικά δεδομένα: " + ex.getMessage());
            }
        }
        System.out.println(report.summary());
        DemoSeeder.seed(s);
    }
}
