package gr.tuc.tuclines.app;

import gr.tuc.tuclines.config.AppSettings;
import gr.tuc.tuclines.integration.*;
import gr.tuc.tuclines.service.*;

import java.nio.file.Path;

/** Οι controllers της εφαρμογής, συνδεδεμένοι μία φορά στην εκκίνηση (σύνθεση εξαρτήσεων χωρίς framework). */
public class AppServices {
    public final ServiceContext ctx;
    public final AppSettings settings;
    public final MockGateway gateway;
    public final IAgencyService agencyService;
    public final TeamService team;
    public final PricingService pricing;
    public final InventoryService inventory = new InventoryService();
    public final AuthController auth;
    public final BookingController bookings;
    public final PaymentController payments;
    public final CancellationController cancellations;
    public final CheckInController checkIn;
    public final ProfileController profile;
    public final AdminController admin;
    public final TripOperationsService ops;
    public final WeatherMonitorController weather;
    public final AgencyRequestProcessor agencyRequests;
    public final ReportService reports;
    public final NotificationController notifications;

    public AppServices(ServiceContext ctx, AppSettings settings, MockGateway gateway) {
        this.ctx = ctx;
        this.settings = settings;
        this.gateway = gateway;
        this.agencyService = new AgencyServiceAdapter(gateway);
        this.team = new TeamService(gateway);
        this.pricing = new PricingService(ctx.db);
        this.auth = new AuthController(ctx);
        this.bookings = new BookingController(ctx, pricing, inventory);
        // [Factory Method] νέα «μέθοδος πληρωμής» με μία εγγραφή: το πορτοφόλι πελάτη (FR-CANC-07)
        ctx.payments.register(WalletPaymentGateway.NAME, () -> new WalletPaymentGateway(ctx));
        this.payments = new PaymentController(ctx);
        this.cancellations = new CancellationController(ctx, inventory, payments);
        this.checkIn = new CheckInController(ctx);
        this.profile = new ProfileController(ctx);
        this.admin = new AdminController(ctx);
        this.ops = new TripOperationsService(ctx, inventory, cancellations);
        this.weather = new WeatherMonitorController(ctx, ops);
        this.agencyRequests = new AgencyRequestProcessor(ctx, inventory, pricing, cancellations);
        this.reports = new ReportService(ctx);
        this.notifications = new NotificationController(ctx);
        // [Observer] εγγραφή των observers στα γεγονότα του πεδίου
        ctx.events.subscribe(notifications);
        ctx.events.subscribe(new SalesEventRecorder(ctx));
    }

    /** Ο ενεργός πάροχος καιρού (ρύθμιση διαχειριστή) – επιλέγεται σε κάθε βήμα. */
    public IWeatherService weatherService() {
        return WeatherServiceFactory.create(ctx.cfg().getWeatherProvider(), gateway);
    }
    public ILegacyDataSource remoteLegacy() { return new RemoteLegacyDataSource(gateway); }
    public ILegacyDataSource localLegacy(Path dir) { return new LocalLegacyDataSource(dir); }
}
