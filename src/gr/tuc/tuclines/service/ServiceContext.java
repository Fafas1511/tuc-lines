package gr.tuc.tuclines.service;

import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.dao.DataStore;
import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.event.EventBus;
import gr.tuc.tuclines.integration.INotificationGateway;
import gr.tuc.tuclines.integration.PaymentAdapterFactory;
import gr.tuc.tuclines.sim.TimeSource;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/** Κοινές εξαρτήσεις των controllers (δίνονται μία φορά στην εκκίνηση – βλ. app.Main). */
public class ServiceContext {
    public final DataStore db;
    public final EventBus events;
    public final TimeSource clock;
    public final PaymentAdapterFactory payments;
    public final INotificationGateway messaging;

    public ServiceContext(DataStore db, EventBus events, TimeSource clock, PaymentAdapterFactory payments, INotificationGateway messaging) {
        this.db = db; this.events = events; this.clock = clock; this.payments = payments; this.messaging = messaging;
    }
    public LocalDateTime now() { return clock.now(); }
    public CompanyConfig cfg() { return CompanyConfig.getInstance(); }
    public void publish(DomainEvent e) { events.publish(e); }

    public static BigDecimal money(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }
    public static String eur(BigDecimal v) { return String.format("%.2f €", v).replace('.', ','); }

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    /** Μοναδικός 6χαρακτήρος κωδικός κράτησης· ντετερμινιστικός (αμφιμονοσήμαντη ανάμιξη της ακολουθίας). */
    public String newBookingCode() {
        while (true) {
            long n = db.nextSeq("booking");
            long x = (n * 0x2F1C9A7L + 0x5A3L) & ((1L << 30) - 1);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) { sb.append(ALPHABET.charAt((int) (x & 31))); x >>= 5; }
            if (!db.bookings.codeExists(sb.toString())) return sb.toString();
        }
    }
    public String newId(String prefix) { return prefix + String.format("%07d", db.nextSeq(prefix)); }
}
