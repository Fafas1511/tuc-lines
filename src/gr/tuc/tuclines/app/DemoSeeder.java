package gr.tuc.tuclines.app;

import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.PasswordHasher;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Δεδομένα επίδειξης που ΔΕΝ υπάρχουν στο παλιό σύστημα: λογαριασμοί προσωπικού, ένας έτοιμος πελάτης,
 * κωδικοί προσφοράς και δρομολόγια για τους επόμενους μήνες. Οι κωδικοί πρόσβασης είναι μόνο για επίδειξη (README).
 */
public final class DemoSeeder {
    private DemoSeeder() { }

    public static void seed(AppServices s) {
        var db = s.ctx.db;
        db.tx(() -> {
            db.staff.save(new StaffUser("admin@tuclines.gr", "Διαχειριστής Συστήματος", Role.ADMIN, PasswordHasher.hash("admin1234")));
            db.staff.save(new StaffUser("clerk@tuclines.gr", "Υπάλληλος Λιμένα Χανίων", Role.PORT_CLERK, PasswordHasher.hash("clerk1234")));
            // Ο πρώτος πελάτης του παλιού συστήματος ενεργοποιείται ως λογαριασμός επίδειξης
            Customer c = db.customers.find("P00001").orElse(new Customer("P00001", "Μιχάλης Μανωλάκης", "mihalis.manolakis@example.gr"));
            c.setPasswordHash(PasswordHasher.hash("demo1234"));
            c.setPreferredChannel(NotificationChannel.IN_APP);
            if (c.getSavedPassengers().isEmpty()) {
                c.getSavedPassengers().add(new SavedPassenger("SP0000001", "Ελένη Μανωλάκη", LocalDate.of(1983, 3, 9), "ΑΝ123456", "F", DiscountType.NONE, null));
                c.getSavedPassengers().add(new SavedPassenger("SP0000002", "Γιώργος Μανωλάκης", LocalDate.of(2016, 5, 20), null, "M", DiscountType.CHILD_50, null));
                c.getSavedVehicles().add(new SavedVehicle("SV0000001", "ΧΝΚ-4521", VehicleCategory.CAR));
            }
            db.customers.save(c);
            db.promoCodes.save(new PromoCode("WELCOME15", new BigDecimal("15"), LocalDate.of(2026, 11, 1), LocalDate.of(2027, 12, 31)));
            db.promoCodes.save(new PromoCode("SUMMER10", new BigDecimal("10"), LocalDate.of(2027, 6, 1), LocalDate.of(2027, 9, 30)));
        });
        LocalDate today = s.ctx.now().toLocalDate();
        int n = s.admin.generateTrips(today.minusDays(1), today.plusDays(60), null);
        System.out.println("Δημιουργήθηκαν " + n + " δρομολόγια από τα πρότυπα.");
    }
}
