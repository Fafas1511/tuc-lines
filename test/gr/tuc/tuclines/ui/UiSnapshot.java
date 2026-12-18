package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.app.Bootstrap;
import gr.tuc.tuclines.integration.PaymentDetails;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.*;
import gr.tuc.tuclines.sim.SimulationEngine;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Εργαλείο ανάπτυξης: αποδίδει τις οθόνες σε PNG χωρίς να εμφανίσει παράθυρα. */
public class UiSnapshot {
    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        Path tmp = Files.createTempDirectory("tuclines-ui");
        Path cfg = tmp.resolve("app.properties");
        Files.writeString(cfg, "api.key=\nserver.url=http://127.0.0.1:9\nserver.timeoutSeconds=1\nserver.maxAttempts=1\ndata.dir=" + tmp.resolve("store") + "\n");
        SimulationEngine.getInstance().freezeAt(LocalDateTime.of(2026, 12, 1, 8, 0));
        AppServices s = Bootstrap.start(cfg);
        Booking b = s.bookings.reserve("P00001", "T103-20261202", bb -> bb
                .addPassenger(new PassengerData("Μιχάλης Μανωλάκης", LocalDate.of(1980, 7, 16), "ΑΒ123456", "M", "GR", AccommodationType.CABIN_2BED, DiscountType.NONE, null, false, false))
                .addPassenger(new PassengerData("Ελένη Μανωλάκη", LocalDate.of(1983, 3, 9), "ΑΝ123456", "F", "GR", AccommodationType.CABIN_2BED, DiscountType.NONE, null, false, false))
                .addVehicle(new VehicleData(VehicleCategory.CAR, "ΧΝΚ-4521", 0)).promo("WELCOME15"));
        s.ctx.payments.register("PELAGOS", () -> new gr.tuc.tuclines.FakePaymentGateway("PELAGOS"));
        s.payments.pay("P00001", b.getBookingCode(), new PaymentController.PaymentRequest(PaymentDetails.card("4000000000000002", "12/29", "123", "M M"),
                false, "Μιχάλης Μανωλάκης", "Χανιά", null, null, null, true));

        SwingUtilities.invokeAndWait(() -> {
            try {
                MainFrame f = new MainFrame(s);
                f.addNotify();
                f.setSize(1280, 820);
                shot(f.getRootPane(), out.resolve("01-login.png"));
                f.onLogin(s.auth.login("mihalis.manolakis@example.gr", "demo1234"));
                CustomerView cv = find(f.getRootPane(), CustomerView.class);
                SearchPanel sp = find(cv, SearchPanel.class);
                sp.refresh();
                shot(f.getRootPane(), out.resolve("02-search.png"));
                JTabbedPane tabs = find(cv, JTabbedPane.class);
                tabs.setSelectedIndex(1);
                shot(f.getRootPane(), out.resolve("03-my-bookings.png"));
                tabs.setSelectedIndex(2);
                shot(f.getRootPane(), out.resolve("04-inbox.png"));
                tabs.setSelectedIndex(3);
                shot(f.getRootPane(), out.resolve("05-profile.png"));
                BookingWizard w = new BookingWizard(f, s, "P00001", s.bookings.trip("T103-20261209"), 2, 1);
                w.addNotify();
                shot(w.getRootPane(), out.resolve("06-wizard-1-passengers.png"));
                w.goTo(1);
                shot(w.getRootPane(), out.resolve("06-wizard-2-vehicles.png"));
                Booking wb = s.bookings.reserve("P00001", "T103-20261209", bb -> bb
                        .addPassenger(new PassengerData("Μιχάλης Μανωλάκης", LocalDate.of(1980, 7, 16), "ΑΒ123456", "M", "GR", AccommodationType.NUMBERED_SEAT, DiscountType.NONE, null, false, false))
                        .addPassenger(new PassengerData("Γιώργος Μανωλάκης", LocalDate.of(2016, 5, 20), null, "M", "GR", AccommodationType.NUMBERED_SEAT, DiscountType.CHILD_50, null, false, false))
                        .addVehicle(new VehicleData(VehicleCategory.CAR, "ΧΝΚ-4521", 0)).promo("WELCOME15"));
                w.showReserved(wb);
                shot(w.getRootPane(), out.resolve("06-wizard-3-summary.png"));
                w.goToPayment();
                shot(w.getRootPane(), out.resolve("06-wizard-4-payment.png"));
                w.dispose();
                JDialog d = new JDialog(f);
                d.setContentPane(BookingWizard.confirmation(s, s.bookings.booking(b.getBookingCode()), () -> { }));
                d.addNotify();
                shot(d.getRootPane(), out.resolve("06-wizard-5-done.png"));
                Booking pend = s.bookings.reserve("P00001", "T103-20261209", bb -> bb.addPassenger(new PassengerData("Μιχάλης Μανωλάκης",
                        LocalDate.of(1980, 7, 16), "ΑΒ1", "M", "GR", AccommodationType.DECK, DiscountType.NONE, null, false, false)));

                f.onLogin(s.auth.login("admin@tuclines.gr", "admin1234"));
                AdminView av = find(f.getRootPane(), AdminView.class);
                shot(f.getRootPane(), out.resolve("07-admin-sim.png"));
                JTabbedPane at = find(av, JTabbedPane.class);
                at.setSelectedIndex(1);
                ((MainFrame.Refreshable) at.getSelectedComponent()).refresh();
                shot(f.getRootPane(), out.resolve("08-admin-trips.png"));
                at.setSelectedIndex(7);
                shot(f.getRootPane(), out.resolve("09-admin-settings.png"));
                f.onLogin(s.auth.login("clerk@tuclines.gr", "clerk1234"));
                shot(f.getRootPane(), out.resolve("10-clerk.png"));
                f.dispose(); d.dispose();
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        System.exit(0);
    }

    static <T> T find(Container c, Class<T> type) {
        for (Component x : c.getComponents()) {
            if (type.isInstance(x)) return type.cast(x);
            if (x instanceof Container cc) { T r = find(cc, type); if (r != null) return r; }
        }
        return null;
    }
    static void shot(JComponent c, Path file) throws Exception {
        Dimension d = new Dimension(1280, 820);
        c.setSize(d);
        layout(c);
        BufferedImage img = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        c.printAll(g);
        g.dispose();
        ImageIO.write(img, "png", new File(file.toString()));
    }
    static void layout(Component c) {
        c.doLayout();
        if (c instanceof Container k) for (Component x : k.getComponents()) layout(x);
    }
}
