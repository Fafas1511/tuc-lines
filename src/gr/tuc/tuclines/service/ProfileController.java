package gr.tuc.tuclines.service;

import gr.tuc.tuclines.integration.PaymentDetails;
import gr.tuc.tuclines.integration.PaymentResult;
import gr.tuc.tuclines.integration.PelagosPayAdapter;
import gr.tuc.tuclines.model.*;

import java.time.LocalDate;
import java.util.List;

/** Διαχείριση προφίλ (UC-08, FR-AUTH-06..11, FR-NOTIF-01). */
public class ProfileController {
    private final ServiceContext ctx;
    public ProfileController(ServiceContext ctx) { this.ctx = ctx; }

    public Customer get(String customerId) {
        return ctx.db.read(() -> ctx.db.customers.find(customerId).orElseThrow(() -> new BusinessException("Άγνωστος πελάτης")));
    }

    public void updatePersonal(String id, String fullName, String email, String mobile, NotificationChannel ch) {
        ctx.db.tx(() -> {
            Customer c = get(id);
            if (fullName == null || fullName.isBlank()) throw new BusinessException("Συμπληρώστε το ονοματεπώνυμο");
            ctx.db.customers.findByEmail(email).filter(o -> !o.getCustomerId().equals(id))
                    .ifPresent(o -> { throw new BusinessException("Το email χρησιμοποιείται από άλλο λογαριασμό"); });
            c.setFullName(fullName.trim()); c.setEmail(email.trim()); c.setMobilePhone(mobile.trim()); c.setPreferredChannel(ch);
            ctx.db.customers.save(c);
        });
    }

    public void saveCompanion(String id, String existingId, String name, LocalDate birth, String doc, String gender, DiscountType d, String discountDoc) {
        if (name == null || name.isBlank() || birth == null) throw new BusinessException("Συμπληρώστε ονοματεπώνυμο και ημερομηνία γέννησης");
        if (d != null && d.needsDocument && (discountDoc == null || discountDoc.isBlank()))
            throw new BusinessException("Για την έκπτωση «" + d.label + "» απαιτείται αριθμός δικαιολογητικού");
        ctx.db.tx(() -> {
            Customer c = get(id);
            c.getSavedPassengers().removeIf(p -> p.savedPassengerId().equals(existingId));
            c.getSavedPassengers().add(new SavedPassenger(existingId != null ? existingId : ctx.newId("SP"), name.trim(), birth, doc, gender,
                    d == null ? DiscountType.NONE : d, discountDoc));
            ctx.db.customers.save(c);
        });
    }
    public void removeCompanion(String id, String spId) {
        ctx.db.tx(() -> { Customer c = get(id); c.getSavedPassengers().removeIf(p -> p.savedPassengerId().equals(spId)); ctx.db.customers.save(c); });
    }

    public void saveVehicle(String id, String existingId, String plate, VehicleCategory cat) {
        if (plate == null || plate.isBlank() || cat == null) throw new BusinessException("Συμπληρώστε αριθμό κυκλοφορίας και κατηγορία");
        ctx.db.tx(() -> {
            Customer c = get(id);
            c.getSavedVehicles().removeIf(v -> v.savedVehicleId().equals(existingId));
            c.getSavedVehicles().add(new SavedVehicle(existingId != null ? existingId : ctx.newId("SV"), plate.trim().toUpperCase(), cat));
            ctx.db.customers.save(c);
        });
    }
    public void removeVehicle(String id, String svId) {
        ctx.db.tx(() -> { Customer c = get(id); c.getSavedVehicles().removeIf(v -> v.savedVehicleId().equals(svId)); ctx.db.customers.save(c); });
    }

    /**
     * Αποθήκευση κάρτας: tokenization στον PelagosPay· αποθηκεύονται μόνο τα 4 τελευταία ψηφία και το token
     * (FR-AUTH-11, ΜΛΑ-05). Η κλήση δικτύου γίνεται εκτός κλειδώματος.
     */
    public void saveCard(String id, String holder, String pan, String exp, String cvv) {
        PaymentDetails d = PaymentDetails.card(pan, exp, cvv, holder);
        PaymentResult r;
        try { r = ctx.payments.getAdapter(PelagosPayAdapter.NAME).tokenize(d); }
        catch (IllegalArgumentException e) { throw new BusinessException(e.getMessage()); }
        if (!r.approved()) throw new BusinessException(r.status() == PaymentResult.Status.UNKNOWN
                ? "Ο πάροχος δεν απάντησε – δοκιμάστε ξανά" : "Η κάρτα δεν έγινε δεκτή: " + r.message());
        ctx.db.tx(() -> {
            Customer c = get(id);
            c.getSavedPaymentMethods().add(new SavedPaymentMethod(ctx.newId("PM"), "CARD", holder, r.last4(), r.token(), exp, null));
            ctx.db.customers.save(c);
        });
    }
    public void saveIris(String id, String mobile) {
        if (mobile == null || !mobile.replaceAll("\\s", "").matches("69\\d{8}")) throw new BusinessException("Δώστε κινητό IRIS της μορφής 69xxxxxxxx");
        ctx.db.tx(() -> {
            Customer c = get(id);
            c.getSavedPaymentMethods().add(new SavedPaymentMethod(ctx.newId("PM"), "IRIS", c.getFullName(), null, null, null, mobile.replaceAll("\\s", "")));
            ctx.db.customers.save(c);
        });
    }
    public void removePaymentMethod(String id, String pmId) {
        ctx.db.tx(() -> { Customer c = get(id); c.getSavedPaymentMethods().removeIf(p -> p.methodId().equals(pmId)); ctx.db.customers.save(c); });
    }
    public void saveBilling(String id, BillingProfile b) {
        if (b.vatNumber() == null || !b.vatNumber().trim().matches("\\d{9}")) throw new BusinessException("Ο ΑΦΜ πρέπει να έχει 9 ψηφία");
        ctx.db.tx(() -> { Customer c = get(id); c.setBillingProfile(b); ctx.db.customers.save(c); });
    }
    public List<NotificationRecord> inbox(String customerId) {
        return ctx.db.read(() -> ctx.db.notifications.findWhere(n -> customerId.equals(n.customerId())).stream()
                .sorted(java.util.Comparator.comparing(NotificationRecord::sentAt).reversed()).toList());
    }
}
