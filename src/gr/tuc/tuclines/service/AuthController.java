package gr.tuc.tuclines.service;

import gr.tuc.tuclines.model.*;

/** Εγγραφή και σύνδεση (UC-02, UC-03, FR-AUTH-01..05). */
public class AuthController {
    /** Ο συνδεδεμένος χρήστης: πελάτης ή προσωπικό. */
    public record Session(Role role, String userId, String displayName) { }

    private final ServiceContext ctx;
    public AuthController(ServiceContext ctx) { this.ctx = ctx; }

    public Session login(String email, String password) {
        if (email == null || email.isBlank()) throw new BusinessException("Συμπληρώστε το email");
        return ctx.db.read(() -> {
            var staff = ctx.db.staff.find(email.trim().toLowerCase());
            if (staff.isPresent() && PasswordHasher.verify(password, staff.get().passwordHash()))
                return new Session(staff.get().role(), staff.get().email(), staff.get().fullName());
            var c = ctx.db.customers.findByEmail(email);
            if (c.isPresent() && c.get().hasAccount() && PasswordHasher.verify(password, c.get().getPasswordHash()))
                return new Session(Role.CUSTOMER, c.get().getCustomerId(), c.get().getFullName());
            throw new BusinessException("Λάθος email ή κωδικός πρόσβασης");
        });
    }

    /**
     * Δημιουργία λογαριασμού. Αν το email υπάρχει ως πελάτης του παλιού συστήματος χωρίς κωδικό, ο λογαριασμός
     * «ενεργοποιείται» (ο πελάτης κρατά το ιστορικό του)· αλλιώς ελέγχεται η μοναδικότητα (FR-AUTH-02).
     */
    public Session register(String fullName, String email, String mobile, String password, NotificationChannel channel) {
        if (fullName == null || fullName.isBlank()) throw new BusinessException("Συμπληρώστε το ονοματεπώνυμο");
        if (email == null || !email.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new BusinessException("Μη έγκυρο email");
        if (mobile == null || !mobile.trim().matches("^\\+?[0-9 ]{10,15}$")) throw new BusinessException("Μη έγκυρο κινητό τηλέφωνο");
        if (password == null || password.length() < 8) throw new BusinessException("Ο κωδικός πρέπει να έχει τουλάχιστον 8 χαρακτήρες");
        return ctx.db.tx(() -> {
            if (ctx.db.staff.find(email.trim().toLowerCase()).isPresent()) throw new BusinessException("Το email χρησιμοποιείται ήδη");
            Customer c = ctx.db.customers.findByEmail(email).orElse(null);
            if (c != null && c.hasAccount()) throw new BusinessException("Υπάρχει ήδη λογαριασμός με αυτό το email");
            if (c == null) c = new Customer(ctx.newId("C"), fullName.trim(), email.trim());
            c.setFullName(fullName.trim());
            c.setMobilePhone(mobile.trim());
            c.setPasswordHash(PasswordHasher.hash(password));
            c.setPreferredChannel(channel == null ? NotificationChannel.EMAIL : channel);
            ctx.db.customers.save(c);
            return new Session(Role.CUSTOMER, c.getCustomerId(), c.getFullName());
        });
    }
}
