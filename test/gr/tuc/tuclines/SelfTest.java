package gr.tuc.tuclines;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.app.Bootstrap;
import gr.tuc.tuclines.dao.Json;
import gr.tuc.tuclines.integration.ErmisGateAdapter;
import gr.tuc.tuclines.integration.PaymentDetails;
import gr.tuc.tuclines.integration.PelagosPayAdapter;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.*;
import gr.tuc.tuclines.sim.SimulationEngine;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Αυτόματοι έλεγχοι των κανόνων του πεδίου χωρίς GUI και χωρίς δίκτυο (εισαγωγή από data/legacy).
 * Εκτέλεση: ./test.sh
 */
public class SelfTest {
    static int passed, failed;
    static final FakePaymentGateway PELAGOS = new FakePaymentGateway("PELAGOS"), ERMIS = new FakePaymentGateway("ERMIS");
    static AppServices s;

    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("tuclines-test");
        Path cfg = tmp.resolve("app.properties");
        Files.writeString(cfg, "api.key=\nserver.url=http://127.0.0.1:9\nserver.timeoutSeconds=1\nserver.maxAttempts=1\ndata.dir=" + tmp.resolve("store") + "\n");
        SimulationEngine.getInstance().freezeAt(LocalDateTime.of(2026, 12, 1, 8, 0));
        s = Bootstrap.start(cfg);
        s.ctx.payments.register(PelagosPayAdapter.NAME, () -> PELAGOS);
        s.ctx.payments.register(ErmisGateAdapter.NAME, () -> ERMIS);

        importAndGeneration();
        pricingAndBooking();
        paymentDeclinedThenRetry();
        cancellationPolicy();
        cabinsAndVehicles();
        agencyFlow();
        weatherDelayThenCancel();
        expiryAndAbuseBlock();
        lifecycleAndCheckIn();
        ledgerIsAppendOnly();
        walletFlow();
        bedsInFourBedCabins();
        noOverbookingUnderConcurrency();
        simulationWithServicesDown();

        System.out.println("\n" + passed + " έλεγχοι πέτυχαν, " + failed + " απέτυχαν");
        System.exit(failed == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------------------------------------
    static void importAndGeneration() {
        section("Εισαγωγή & Prototype");
        check("5 λιμάνια", s.ctx.db.ports.count() == 5);
        check("4 πλοία", s.ctx.db.ships.count() == 4);
        check("16 πρότυπα", s.ctx.db.templates.count() == 16);
        check("150 πελάτες", s.ctx.db.customers.count() == 150);
        check("τέλος υπηρεσίας κατά BR-05", s.ctx.cfg().getServiceFee().compareTo(new BigDecimal("1.50")) == 0);
        Ship kyd = s.ctx.db.ships.find("KYD").orElseThrow();
        check("ΚΥΔΩΝ: 300 θέσεις, 10+30 καμπίνες", kyd.unitCount(AccommodationType.NUMBERED_SEAT) == 300
                && kyd.unitCount(AccommodationType.CABIN_2BED) == 10 && kyd.unitCount(AccommodationType.CABIN_4BED) == 30);
        check("ΑΡΑΔΑΙΝΑ ταχύπλοο", s.ctx.db.ships.find("ARA").orElseThrow().isHighSpeed());
        Trip t = s.ctx.db.trips.find("T103-20261202").orElse(null);   // T103: Δ-Τ-Π-Κ? μάσκα 1010101 → 2/12/2026 Τετάρτη
        check("δρομολόγιο από πρότυπο (sailingId)", t != null && t.getDepartureDateTime().equals(LocalDateTime.of(2026, 12, 2, 21, 0)));
        int again = s.admin.generateTrips(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), null);
        check("η επαναπαραγωγή δεν δημιουργεί διπλότυπα", again == 0);
    }

    static Booking book(String customer, String trip, java.util.function.Consumer<BookingBuilder> f) {
        return s.bookings.reserve(customer, trip, f);
    }
    static PassengerData adult(String name, AccommodationType a) {
        return new PassengerData(name, LocalDate.of(1985, 1, 1), "AB" + Math.abs(name.hashCode() % 100000), "M", "GR", a, DiscountType.NONE, null, false, false);
    }
    static PaymentController.PaymentRequest card(String pan) {
        return new PaymentController.PaymentRequest(PaymentDetails.card(pan, "12/29", "123", "TEST"), false, "Test", "Οδός 1", null, null, null, false);
    }
    static Booking pay(String customer, String code, PaymentController.PaymentRequest r) {
        return s.payments.pay(customer, code, r).booking();
    }

    static void pricingAndBooking() {
        section("Αναζήτηση, τιμολόγηση, κράτηση, πληρωμή (UC-01/04/06)");
        var offers = s.bookings.search("CHQ", "PIR", LocalDate.of(2026, 12, 2), 3, 1);
        check("αναζήτηση: επιλεγμένη + επόμενη ημέρα", offers.size() >= 1 && offers.get(0).trip().getTripId().equals("T103-20261202"));
        expectFail("ίδια λιμάνια", () -> s.bookings.search("CHQ", "CHQ", LocalDate.of(2026, 12, 2), 1, 0));
        Booking b = book("P00001", "T103-20261202", bb -> bb
                .addPassenger(adult("Α Ενήλικος", AccommodationType.NUMBERED_SEAT))
                .addPassenger(adult("Β Ενήλικος", AccommodationType.NUMBERED_SEAT))
                .addPassenger(new PassengerData("Γ Παιδί", LocalDate.of(2018, 5, 5), null, "F", "GR", AccommodationType.NUMBERED_SEAT, DiscountType.CHILD_50, null, false, false))
                .addVehicle(new VehicleData(VehicleCategory.CAR, "ΧΝΚ1234", 0))
                .promo("WELCOME15"));
        // Χαμηλή σεζόν CHQ-PIR: ΘΕΣΗ 42, ΙΧ 80. Ενήλικες: 15% promo → 35,70· παιδί: 50% → 21,00· ΙΧ: 15% → 68,00· τέλη 3×1,50
        BigDecimal expected = new BigDecimal("35.70").multiply(BigDecimal.valueOf(2)).add(new BigDecimal("21.00")).add(new BigDecimal("68.00")).add(new BigDecimal("4.50"));
        check("σύνολο = " + expected + " (βρέθηκε " + b.getTotalAmount() + ")", b.getTotalAmount().compareTo(expected) == 0);
        List<String> seats = b.getPassengerTickets().stream().map(PassengerTicket::getSeatOrCabinNumber).toList();
        check("γειτονικές θέσεις " + seats, Integer.parseInt(seats.get(1)) == Integer.parseInt(seats.get(0)) + 1 && Integer.parseInt(seats.get(2)) == Integer.parseInt(seats.get(0)) + 2);
        check("κατάσταση PENDING_PAYMENT, λήξη +15'", b.getStatus() == BookingStatus.PENDING_PAYMENT && b.getExpiresAt().equals(s.ctx.now().plusMinutes(15)));
        Booking paid = pay("P00001", b.getBookingCode(), card("4000000000000002"));
        check("πληρωμή → CONFIRMED", paid.getStatus() == BookingStatus.CONFIRMED);
        check("κωδικός 6 χαρακτήρων", paid.getBookingCode().length() == 6);
        check("καθολικό PAYMENT", s.ctx.db.ledger.findWhere(t -> t.bookingCode() != null && t.bookingCode().equals(b.getBookingCode()) && t.type() == TransactionType.PAYMENT).size() == 1);
        check("δήλωση πώλησης SOLD (SEAT×3, CAR×1)", s.ctx.db.salesEvents.findWhere(e -> e.getSailingId().equals("T103-20261202") && e.getType().equals("SOLD")
                && e.getItems().getOrDefault("SEAT", 0) == 3 && e.getItems().getOrDefault("CAR", 0) == 1).size() == 1);
        check("ειδοποίηση επιβεβαίωσης", s.ctx.db.notifications.findWhere(n -> b.getBookingCode().equals(n.bookingCode())).size() >= 1);
        expectFail("όχημα με ανήλικο οδηγό", () -> book("P00001", "T103-20261202", bb -> bb
                .addPassenger(adult("Ενήλικος", AccommodationType.DECK))
                .addPassenger(new PassengerData("Παιδί", LocalDate.of(2015, 1, 1), null, "M", "GR", AccommodationType.DECK, DiscountType.NONE, null, false, false))
                .addVehicle(new VehicleData(VehicleCategory.CAR, "ΑΑΑ1111", 1))));
        expectFail("10 επιβάτες", () -> book("P00001", "T103-20261202", bb -> { for (int i = 0; i < 10; i++) bb.addPassenger(adult("Ε" + i, AccommodationType.DECK)); }));
        expectFail("φοιτητής χωρίς δικαιολογητικό", () -> book("P00001", "T103-20261202", bb -> bb.addPassenger(
                new PassengerData("Φοιτ", LocalDate.of(2004, 1, 1), "X1", "M", "GR", AccommodationType.DECK, DiscountType.STUDENT_25, null, false, false))));
        // Μόνιμος κάτοικος + promo: 1 − 0,70·0,85 = 40,5%
        Booking r = book("P00001", "T103-20261202", bb -> bb.promo("WELCOME15").addPassenger(
                new PassengerData("Κάτοικος", LocalDate.of(1970, 1, 1), "K1", "M", "GR", AccommodationType.DECK, DiscountType.PERMANENT_RESIDENT_30, "MK-1", false, false)));
        check("κάτοικος: 30% + promo σωρευτικά (32 → 19,04 + 1,50)", r.getTotalAmount().compareTo(new BigDecimal("20.54")) == 0);
        s.bookings.abandon("P00001", r.getBookingCode());
    }

    static void paymentDeclinedThenRetry() {
        section("Πάροχοι πληρωμών: απόρριψη, άγνωστη έκβαση, IRIS (FR-PAY-07/08, οδηγός §5)");
        Booking b = book("P00001", "T104-20261202", bb -> bb.addPassenger(adult("Πληρωτής", AccommodationType.DECK)));
        expectFail("κάρτα …9904 (ανεπαρκές υπόλοιπο)", () -> pay("P00001", b.getBookingCode(), card("4000000000009904")));
        check("η κράτηση παραμένει σε αναμονή, νέο κλειδί για νέα προσπάθεια",
                s.bookings.booking(b.getBookingCode()).getStatus() == BookingStatus.PENDING_PAYMENT && s.bookings.booking(b.getBookingCode()).getPaymentAttempt() == 2);
        var irisReq = new PaymentController.PaymentRequest(PaymentDetails.iris("6912345601"), false, "Test", "Οδός", null, null, null, false);
        var o = s.payments.pay("P00001", b.getBookingCode(), irisReq);
        check("IRIS → εκκρεμεί (θέσεις δεσμευμένες)", o.outcome() == PaymentController.Outcome.PENDING && s.bookings.booking(b.getBookingCode()).getPendingPaymentId() != null);
        expectFail("νέα πληρωμή ενώ εκκρεμεί IRIS", () -> s.payments.pay("P00001", b.getBookingCode(), card("4000000000000002")));
        int before = s.ctx.db.tx(() -> s.ops.expireHolds(s.ctx.now().plusMinutes(20)));
        check("η λήξη 15' δεν αποδεσμεύει όσο εκκρεμεί IRIS", s.bookings.booking(b.getBookingCode()).getStatus() == BookingStatus.PENDING_PAYMENT);
        check("1ος έλεγχος: ακόμη εκκρεμεί", s.payments.checkPending(b.getBookingCode()).outcome() == PaymentController.Outcome.PENDING);
        var ok = s.payments.checkPending(b.getBookingCode());
        check("2ος έλεγχος: εγκρίθηκε → CONFIRMED", ok.outcome() == PaymentController.Outcome.CONFIRMED && ok.booking().getStatus() == BookingStatus.CONFIRMED
                && "ERMIS".equals(ok.booking().getPaymentProvider()));

        Booking c = book("P00001", "T104-20261202", bb -> bb.addPassenger(adult("Άρνηση", AccommodationType.DECK)));
        s.payments.pay("P00001", c.getBookingCode(), new PaymentController.PaymentRequest(PaymentDetails.iris("6912345602"), false, "T", "Ο", null, null, null, false));
        s.payments.checkPending(c.getBookingCode());
        expectFail("IRIS …02: ο πελάτης αρνείται", () -> s.payments.checkPending(c.getBookingCode()));
        check("μετά την άρνηση: χωρίς εκκρεμότητα, νέα προσπάθεια επιτρέπεται", s.bookings.booking(c.getBookingCode()).getPendingPaymentId() == null);

        Booking u = book("P00001", "T104-20261202", bb -> bb.addPassenger(adult("Timeout", AccommodationType.DECK)));
        Booking paid = pay("P00001", u.getBookingCode(), card("4000000000000507"));
        long times = PELAGOS.charges.keySet().stream().filter(k -> k.startsWith(u.getBookingCode() + "-PAY")).count();
        check("άγνωστη έκβαση → εντοπίστηκε με το κλειδί, CONFIRMED", paid.getStatus() == BookingStatus.CONFIRMED);
        check("ΜΙΑ χρέωση παρά την άγνωστη πρώτη απάντηση", times == 1);
        Booking tok = book("P00001", "T104-20261202", bb -> bb.addPassenger(adult("Token", AccommodationType.DECK)));
        pay("P00001", tok.getBookingCode(), new PaymentController.PaymentRequest(PaymentDetails.card("5100000000000008", "12/30", "123", "T"), false, "T", "Ο", null, null, null, true));
        check("αποθήκευση κάρτας ως token (μόνο 4 ψηφία)", s.profile.get("P00001").getSavedPaymentMethods().stream()
                .anyMatch(m -> "0008".equals(m.last4Digits()) && m.paymentGatewayToken() != null));
    }

    static void cancellationPolicy() {
        section("Ακύρωση & επιστροφή (UC-07, BR-07)");
        // > 7 ημέρες: 90% του ναύλου, χωρίς το τέλος
        Booking b = book("P00001", "T103-20261216", bb -> bb.addPassenger(adult("Α", AccommodationType.DECK)).addPassenger(adult("Β", AccommodationType.DECK)));
        pay("P00001", b.getBookingCode(), card("4000000000000002"));
        String second = b.getPassengerTickets().get(1).getTicketNumber();
        var p = s.cancellations.preview("P00001", b.getBookingCode(), Set.of(second));
        check(">7 ημ.: 90% × 32,00 = 28,80 (βρέθηκε " + p.total() + ")", p.total().compareTo(new BigDecimal("28.80")) == 0);
        s.cancellations.confirm("P00001", b.getBookingCode(), Set.of(second));
        Booking after = s.bookings.booking(b.getBookingCode());
        check("μερική ακύρωση: η κράτηση μένει CONFIRMED", after.getStatus() == BookingStatus.CONFIRMED && after.activePassengers().size() == 1);
        check("επιστροφή στον ίδιο πάροχο με κλειδί -RF-1", PELAGOS.refunds.containsKey(b.getBookingCode() + "-RF-1"));
        check("καθολικό REFUND 28,80", s.ctx.db.ledger.findWhere(t -> b.getBookingCode().equals(t.bookingCode()) && t.type() == TransactionType.REFUND
                && t.amount().compareTo(new BigDecimal("28.80")) == 0).size() == 1);
        check("δήλωση CANCELLED DECK×1", s.ctx.db.salesEvents.findWhere(e -> e.getType().equals("CANCELLED") && e.getSailingId().equals("T103-20261216")
                && e.getItems().getOrDefault("DECK", 0) == 1).size() == 1);
        // 7ημ–24ω: 50%  (T103-20261204 – Παρασκευή 4/12, σε 3,5 ημέρες)
        Booking c = book("P00001", "T103-20261204", bb -> bb.addPassenger(adult("Γ", AccommodationType.DECK)));
        pay("P00001", c.getBookingCode(), card("4000000000000002"));
        check("7ημ–24ω: 50% × 32,00 = 16,00", s.cancellations.preview("P00001", c.getBookingCode(), null).total().compareTo(new BigDecimal("16.00")) == 0);
        // Ο πάροχος δεν απαντά στην επιστροφή: η ακύρωση ολοκληρώνεται, η επιστροφή μένει οφειλόμενη και ξαναδοκιμάζεται
        PELAGOS.failRefunds = true;
        s.cancellations.confirm("P00001", c.getBookingCode(), null);
        check("ακύρωση ολοκληρώθηκε, επιστροφή εκκρεμεί", s.bookings.booking(c.getBookingCode()).getStatus() == BookingStatus.CANCELLED
                && s.cancellations.refundPending(c.getBookingCode()));
        PELAGOS.failRefunds = false;
        s.payments.settleAllRefunds();
        check("νέα προσπάθεια → εκτελέστηκε (16,00)", !s.cancellations.refundPending(c.getBookingCode())
                && s.ctx.db.ledger.findWhere(t -> c.getBookingCode().equals(t.bookingCode()) && t.type() == TransactionType.REFUND).size() == 1);
    }

    static void cabinsAndVehicles() {
        section("Καμπίνες ως ενιαίες μονάδες, ανελκυστήρας (FR-PRIC-02, FR-BK-13)");
        Booking b = book("P00001", "T103-20261209", bb -> bb
                .addPassenger(adult("Κ1", AccommodationType.CABIN_4BED))
                .addPassenger(adult("Κ2", AccommodationType.CABIN_4BED))
                .addPassenger(new PassengerData("Κ3", LocalDate.of(1990, 1, 1), "Z9", "M", "GR", AccommodationType.CABIN_4BED, DiscountType.NONE, null, true, false)));
        Set<String> cabins = new HashSet<>();
        b.getPassengerTickets().forEach(x -> cabins.add(x.getSeatOrCabinNumber()));
        check("3 επιβάτες σε 1 τετράκλινη", cabins.size() == 1);
        check("μία χρέωση καμπίνας (210 + 3×1,50 = 214,50)", b.getTotalAmount().compareTo(new BigDecimal("214.50")) == 0);
        SeatUnit u = s.ctx.db.ships.find("KYD").orElseThrow().getUnits().stream().filter(x -> x.number().equals(cabins.iterator().next())).findFirst().orElseThrow();
        check("αμαξίδιο → καμπίνα κοντά σε ανελκυστήρα", u.nearElevator());
        pay("P00001", b.getBookingCode(), card("4000000000000002"));
        expectFail("μερική ακύρωση καμπίνας", () -> s.cancellations.preview("P00001", b.getBookingCode(), Set.of(b.getPassengerTickets().get(0).getTicketNumber())));
    }

    static Map<String, Object> req(String id, String agency, String type, String ref, String created) {
        Map<String, Object> m = Json.obj();
        m.put("requestId", id); m.put("agencyCode", agency); m.put("type", type); m.put("agencyRef", ref); m.put("createdAt", created);
        return m;
    }
    @SuppressWarnings("unchecked")
    static void agencyFlow() {
        section("Αιτήματα πρακτορείων – Chain of Responsibility (UC-21)");
        Map<String, Object> r1 = req("T-R1", "AEGH", "RESERVE", "AEGH-1", "2026-12-01T07:30:00");
        Map<String, Object> sail = Json.obj();
        sail.put("sailingId", "T103-20261209"); sail.put("fromPort", "CHQ"); sail.put("toPort", "PIR"); sail.put("departure", "2026-12-09T21:00:00");
        r1.put("sailing", sail);
        r1.put("accommodations", List.of(Map.of("category", "CABIN_4", "quantity", 1, "occupantsPerCabin", 2), Map.of("category", "DECK", "quantity", 1)));
        r1.put("vehicles", List.of(Map.of("category", "CAR", "quantity", 1)));
        Map<String, Object> i1 = req("T-I1", "AEGH", "ISSUE", "AEGH-1", "2026-12-01T07:40:00");
        i1.put("passengers", List.of(
                Map.of("index", 0, "firstName", "Maria", "lastName", "Papadaki", "sex", "F", "birthDate", "1980-04-02", "idDocument", "AK1", "discountCategory", "RESIDENT", "discountDocument", "BMK-1", "accommodationIndex", 0, "cabinNo", 1),
                Map.of("index", 1, "firstName", "Nikos", "lastName", "Papadakis", "sex", "M", "birthDate", "1978-01-01", "idDocument", "AK2", "discountCategory", "NONE", "accommodationIndex", 0, "cabinNo", 1),
                Map.of("index", 2, "firstName", "Eleni", "lastName", "Papadaki", "sex", "F", "birthDate", "2012-01-01", "discountCategory", "NONE", "accommodationIndex", 1)));
        i1.put("vehicles", List.of(Map.of("index", 0, "category", "CAR", "plateNumber", "HPK-4521", "driverIndex", 1)));
        Map<String, Object> dup = new LinkedHashMap<>(r1);
        Map<String, Object> bad = req("T-X1", "NOPE", "RESERVE", "X-1", "2026-12-01T07:10:00");
        bad.put("sailing", sail); bad.put("accommodations", List.of(Map.of("category", "DECK", "quantity", 1)));
        Map<String, Object> big = req("T-K1", "KYDT", "RESERVE", "KYDT-1", "2026-12-01T07:05:00");
        big.put("sailing", sail); big.put("accommodations", List.of(Map.of("category", "CABIN_4", "quantity", 2, "occupantsPerCabin", 4)));
        Map<String, Object> bigIssue = req("T-K2", "KYDT", "ISSUE", "KYDT-1", "2026-12-01T07:50:00");
        List<Object> pax = new ArrayList<>();
        for (int i = 0; i < 8; i++) pax.add(Map.of("index", i, "firstName", "P" + i, "lastName", "X", "birthDate", "1980-01-01", "idDocument", "D" + i,
                "discountCategory", "NONE", "accommodationIndex", 0, "cabinNo", i < 4 ? 1 : 2));
        bigIssue.put("passengers", pax);
        Map<String, Object> settle = req("T-S1", "AEGH", "SETTLEMENT", null, "2026-12-01T07:55:00");
        settle.put("amount", 100.0); settle.put("currency", "EUR"); settle.put("paymentReference", "AEGH-TRF-1");

        // Το KYDT έχει όριο 2.500 € (εκτός BR-08 στο παλιό σύστημα)· φέρνουμε την οφειλή κοντά στο όριο
        s.ctx.db.tx(() -> { Agency k = s.ctx.db.agencies.find("KYDT").orElseThrow(); k.setCurrentBalanceDebt(new BigDecimal("2200.00")); s.ctx.db.agencies.save(k); });
        var fresh = s.agencyRequests.ingest(List.of(r1, i1, dup, bad, big, bigIssue, settle));
        check("dedup: ίδιο requestId μία φορά", fresh.size() == 6);
        var done = s.agencyRequests.processPending();
        check("όλα επεξεργάστηκαν με ένα αποτέλεσμα", done.size() == 6);
        AgencyRequest R1 = s.ctx.db.agencyRequests.find("T-R1").orElseThrow(), I1 = s.ctx.db.agencyRequests.find("T-I1").orElseThrow();
        check("RESERVE αποδεκτό με κωδικό", Boolean.TRUE.equals(R1.getApproved()) && R1.getBookingCode() != null);
        check("ISSUE αποδεκτό: " + I1.getRejectionReason(), Boolean.TRUE.equals(I1.getApproved()));
        check("άγνωστο πρακτορείο → REJECTED", Boolean.FALSE.equals(s.ctx.db.agencyRequests.find("T-X1").orElseThrow().getApproved()));
        AgencyRequest K2 = s.ctx.db.agencyRequests.find("T-K2").orElseThrow();
        check("υπέρβαση πιστωτικού ορίου KYDT → REJECTED (" + K2.getRejectionReason() + ")", Boolean.FALSE.equals(K2.getApproved()) && K2.getRejectionReason().contains("πιστωτικού"));
        Booking ab = s.ctx.db.bookings.find(R1.getBookingCode()).orElseThrow();
        // Υψηλή/χαμηλή: Δεκέμβριος = χαμηλή. Καμπίνα4 210, κάτοικος δεν εκπίπτει καμπίνα· DECK παιδί 13 ετών 32· ΙΧ 80
        // καθαρός ναύλος 322 × 0,92 = 296,24 + 3 × 1,50 = 300,74
        Agency aegh = s.ctx.db.agencies.find("AEGH").orElseThrow();
        check("χρέωση πρακτορείου = καθαρό × (1 − 8%) + τέλη = 300,74 (" + ab.getTotalAmount() + ")", ab.getTotalAmount().compareTo(new BigDecimal("300.74")) == 0);
        check("οφειλή AEGH = 300,74 − 100 εξόφληση", aegh.getCurrentBalanceDebt().compareTo(new BigDecimal("200.74")) == 0);
        Map<String, Object> cancel = req("T-C1", "AEGH", "CANCEL", "AEGH-1", "2026-12-01T08:30:00");
        cancel.put("passengerIndexes", List.of(2));
        s.agencyRequests.ingest(List.of(cancel));
        s.agencyRequests.processPending();
        check("μερική ακύρωση πρακτορείου → πίστωση 90%×32×0,92 = 26,50",
                s.ctx.db.agencies.find("AEGH").orElseThrow().getCurrentBalanceDebt().compareTo(new BigDecimal("174.24")) == 0);
        check("αποτελέσματα προς αποστολή", s.agencyRequests.unsentResults().size() == 7);
    }

    static void weatherDelayThenCancel() {
        section("Πολιτική καιρού – Strategy (UC-23/25)");
        LocalDateTime now = s.ctx.now();
        Trip t = s.ctx.db.trips.find("T103-20261202").orElseThrow();
        WeatherBulletin ban = new WeatherBulletin("W-1", "CHQ", now, WeatherBulletin.Kind.DEPARTURE_BAN,
                LocalDateTime.of(2026, 12, 2, 19, 0), LocalDateTime.of(2026, 12, 2, 23, 0), null, null, "test", now);
        s.ctx.db.tx(() -> { s.weather.ingest(new ArrayList<>(List.of(ban))); s.weather.evaluate(LocalDateTime.of(2026, 12, 2, 14, 0)); });
        t = s.ctx.db.trips.find("T103-20261202").orElseThrow();
        check("απαγορευτικό έως 23:00 → καθυστέρηση 120'", t.getStatus() == TripStatus.DELAYED && t.getDelayMinutes() == 120);
        String paidCode = s.ctx.db.bookings.findByTrip(t.getTripId()).stream().filter(b -> b.getStatus() == BookingStatus.CONFIRMED).findFirst().orElseThrow().getBookingCode();
        WeatherBulletin ext = new WeatherBulletin("W-2", "CHQ", now, WeatherBulletin.Kind.DEPARTURE_BAN,
                LocalDateTime.of(2026, 12, 2, 19, 0), LocalDateTime.of(2026, 12, 3, 2, 0), null, "W-1", "test", now);
        s.ctx.db.tx(() -> { s.weather.ingest(new ArrayList<>(List.of(ext))); s.weather.evaluate(LocalDateTime.of(2026, 12, 2, 15, 0)); });
        t = s.ctx.db.trips.find("T103-20261202").orElseThrow();
        check("παράταση έως 02:00 (> 3ω) → ακύρωση", t.getStatus() == TripStatus.CANCELLED);
        Booking b = s.ctx.db.bookings.find(paidCode).orElseThrow();
        check("πλήρης επιστροφή 100% (ναύλος + τέλη) = " + b.getRefundedAmount(), b.getStatus() == BookingStatus.CANCELLED && b.getRefundedAmount().compareTo(b.getTotalAmount()) == 0);
        s.payments.settleAllRefunds();
        check("οι επιστροφές 100% εκτελέστηκαν στον πάροχο", !s.cancellations.refundPending(paidCode));
        check("ειδοποίηση ακύρωσης", s.ctx.db.notifications.findWhere(n -> paidCode.equals(n.bookingCode()) && n.messageBody().contains("Ακύρωση δρομολογίου")).size() == 1);
        // Ταχύπλοο: 7 Bft → ακύρωση
        WeatherBulletin wind = new WeatherBulletin("W-3", "HER", now, WeatherBulletin.Kind.WIND_FORECAST,
                LocalDateTime.of(2026, 12, 2, 6, 0), LocalDateTime.of(2026, 12, 2, 12, 0), 7, null, "test", now);
        WeatherBulletin invalid = new WeatherBulletin("W-4", "XXX", now, WeatherBulletin.Kind.WIND_FORECAST,
                LocalDateTime.of(2026, 12, 2, 6, 0), LocalDateTime.of(2026, 12, 2, 12, 0), 15, null, "test", now);
        List<String> log = s.ctx.db.tx(() -> s.weather.ingest(new ArrayList<>(List.of(wind, invalid))));
        check("άκυρο δελτίο απορρίπτεται μόνο αυτό", s.ctx.db.bulletins.find("W-4").isEmpty() && s.ctx.db.bulletins.find("W-3").isPresent());
    }

    static void expiryAndAbuseBlock() {
        section("Λήξη 15λεπτων δεσμεύσεων & κανόνας κατάχρησης (UC-22, BR-11)");
        for (int i = 0; i < 6; i++) {
            book("P00002x".substring(0, 6), "T103-20261223", bb -> bb.addPassenger(adult("Χ", AccommodationType.DECK)));
        }
        int before = s.ctx.db.trips.find("T103-20261223").orElseThrow().getDeckUsed();
        int n = s.ctx.db.tx(() -> s.ops.expireHolds(s.ctx.now().plusMinutes(16)));
        check("οι 6 δεσμεύσεις του πελάτη έληξαν", n >= 6 && s.ctx.db.customers.find("P00002").orElseThrow().getExpiredBookingTimes().size() == 6);
        check("αποδέσμευση καταστρώματος", s.ctx.db.trips.find("T103-20261223").orElseThrow().getDeckUsed() == before - 6);
        check("αποκλεισμός πελάτη για την ημέρα", s.ctx.db.customers.find("P00002").orElseThrow().isBlockedOn(s.ctx.now().toLocalDate()));
        expectFail("νέα δέσμευση από αποκλεισμένο", () -> book("P00002", "T103-20261223", bb -> bb.addPassenger(adult("Χ", AccommodationType.DECK))));
        check("ειδοποίηση διαχειριστή", s.ctx.db.notifications.findWhere(x -> x.messageBody().contains("BR-11")).size() == 1);
    }

    static void lifecycleAndCheckIn() {
        section("Κύκλος ζωής δρομολογίου – State & check-in (UC-24, UC-13)");
        Booking b = book("P00001", "T103-20261216", bb -> bb.addPassenger(adult("Check In", AccommodationType.DECK))
                .addVehicle(new VehicleData(VehicleCategory.MOTORCYCLE, "ΜΟΤ-12", 0)));
        pay("P00001", b.getBookingCode(), card("4000000000000002"));
        Booking noShow = book("P00001", "T103-20261216", bb -> bb.addPassenger(adult("No Show", AccommodationType.DECK)));
        pay("P00001", noShow.getBookingCode(), card("4000000000000002"));
        expectFail("check-in πριν ανοίξει", () -> s.checkIn.checkInPassenger(b.getBookingCode(), b.getPassengerTickets().get(0).getTicketNumber(), true, true));
        s.ctx.db.tx(() -> s.ops.advanceLifecycle(LocalDateTime.of(2026, 12, 16, 18, 0)));
        check("18:00 → CHECK_IN_OPEN", s.ctx.db.trips.find("T103-20261216").orElseThrow().getStatus() == TripStatus.CHECK_IN_OPEN);
        expectFail("όχημα πριν τον οδηγό", () -> s.checkIn.checkInVehicle(b.getBookingCode(), b.getVehicleTickets().get(0).getTicketNumber(), "ΜΟΤ-12", true));
        s.checkIn.checkInPassenger(b.getBookingCode(), b.getPassengerTickets().get(0).getTicketNumber(), true, false);
        expectFail("λάθος πινακίδα", () -> s.checkIn.checkInVehicle(b.getBookingCode(), b.getVehicleTickets().get(0).getTicketNumber(), "ΑΑΑ-1", true));
        s.checkIn.checkInVehicle(b.getBookingCode(), b.getVehicleTickets().get(0).getTicketNumber(), "μοτ 12", true);
        check("όλοι check-in → CHECKED_IN", s.bookings.booking(b.getBookingCode()).getStatus() == BookingStatus.CHECKED_IN);
        s.ctx.db.tx(() -> s.ops.advanceLifecycle(LocalDateTime.of(2026, 12, 16, 20, 30)));
        check("20:30 → CHECK_IN_CLOSED", s.ctx.db.trips.find("T103-20261216").orElseThrow().getStatus() == TripStatus.CHECK_IN_CLOSED);
        s.ctx.db.tx(() -> s.ops.advanceLifecycle(LocalDateTime.of(2026, 12, 16, 21, 0)));
        check("21:00 → DEPARTED", s.ctx.db.trips.find("T103-20261216").orElseThrow().getStatus() == TripStatus.DEPARTED);
        check("χωρίς check-in → NO_SHOW", s.bookings.booking(noShow.getBookingCode()).getStatus() == BookingStatus.NO_SHOW);
        s.ctx.db.tx(() -> s.ops.advanceLifecycle(LocalDateTime.of(2026, 12, 17, 6, 0)));
        check("άφιξη → COMPLETED (δρομολόγιο & κράτηση)", s.ctx.db.trips.find("T103-20261216").orElseThrow().getStatus() == TripStatus.COMPLETED
                && s.bookings.booking(b.getBookingCode()).getStatus() == BookingStatus.COMPLETED);
        expectFail("μη επιτρεπτή μετάβαση COMPLETED → CHECK_IN_OPEN", () -> s.ctx.db.trips.find("T103-20261216").orElseThrow().openCheckIn());
    }

    static void ledgerIsAppendOnly() {
        section("Αμεταβλητότητα καθολικού (BR-12, ΜΛΑ-06)");
        var any = s.ctx.db.ledger.findAll().get(0);
        expectFail("διαγραφή κίνησης", () -> s.ctx.db.ledger.delete(any.transactionId()));
        expectFail("αντικατάσταση κίνησης", () -> s.ctx.db.ledger.save(any));
        int before = s.ctx.db.ledger.count();
        s.ctx.db.tx(() -> new LedgerService(s.ctx).reverse(any.transactionId(), "Δοκιμή αντιλογισμού"));
        check("αντιλογισμός = νέα εγγραφή", s.ctx.db.ledger.count() == before + 1);
        check("κωδικοί κατακερματισμένοι", s.ctx.db.customers.find("P00001").orElseThrow().getPasswordHash().startsWith("pbkdf2$"));
        check("καμία πλήρης κάρτα στο δίσκο", s.ctx.db.customers.findAll().stream().flatMap(c -> c.getSavedPaymentMethods().stream())
                .noneMatch(p -> p.last4Digits() != null && p.last4Digits().length() > 4));
    }

    static void noOverbookingUnderConcurrency() throws Exception {
        section("Καμία διπλοκράτηση υπό ταυτόχρονη πρόσβαση (ΜΛΑ-01)");
        String trip = "T104-20261230";
        Trip t = s.ctx.db.trips.find(trip).orElseThrow();
        int seats = t.available(AccommodationType.NUMBERED_SEAT);
        ExecutorService pool = Executors.newFixedThreadPool(12);
        AtomicInteger ok = new AtomicInteger(), rejected = new AtomicInteger();
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < 160; i++) {
            fs.add(pool.submit(() -> {
                try {
                    book("P00001", trip, bb -> { for (int k = 0; k < 2; k++) bb.addPassenger(adult("Π" + k, AccommodationType.NUMBERED_SEAT)); });
                    ok.incrementAndGet();
                } catch (BusinessException e) { rejected.incrementAndGet(); }
            }));
        }
        for (Future<?> f : fs) f.get();
        pool.shutdown();
        Trip after = s.ctx.db.trips.find(trip).orElseThrow();
        Set<String> all = new HashSet<>();
        int dup = 0;
        for (Booking b : s.ctx.db.bookings.findByTrip(trip))
            for (PassengerTicket p : b.activePassengers()) if (!all.add(p.getSeatOrCabinNumber())) dup++;
        check("0 διπλές θέσεις (" + ok + " κρατήσεις, " + rejected + " απορρίψεις)", dup == 0);
        check("δεν ξεπεράστηκε η χωρητικότητα", ok.get() * 2 <= seats && after.available(AccommodationType.NUMBERED_SEAT) >= 0);
        check("κατειλημμένες = πωλημένες", after.getOccupiedUnits().size() == all.size());
    }

    static void walletFlow() {
        section("Πορτοφόλι πελάτη (FR-CANC-07) – νέος «πάροχος» μέσω Factory Method");
        BigDecimal start = s.payments.walletBalance("P00001");
        Booking b = book("P00001", "T103-20261230", bb -> bb.addPassenger(adult("Πορτοφόλι Α", AccommodationType.DECK)).addPassenger(adult("Πορτοφόλι Β", AccommodationType.DECK)));
        pay("P00001", b.getBookingCode(), card("4000000000000002"));
        s.cancellations.confirm("P00001", b.getBookingCode(), null, true);
        BigDecimal afterCancel = s.payments.walletBalance("P00001");
        check("ακύρωση με επιστροφή στο πορτοφόλι: +57,60 (90% × 2 × 32)", afterCancel.subtract(start).compareTo(new BigDecimal("57.60")) == 0);
        check("καμία επιστροφή στην κάρτα", !PELAGOS.refunds.containsKey(b.getBookingCode() + "-RF-1"));
        check("καθολικό: REFUND (WALLET) + WALLET_CREDIT (μία φορά)", s.ctx.db.ledger.findWhere(t -> b.getBookingCode().equals(t.bookingCode())
                && (t.type() == TransactionType.WALLET_CREDIT || t.type() == TransactionType.REFUND && "WALLET".equals(t.paymentMethod()))).size() == 2);
        Booking w = book("P00001", "T103-20261230", bb -> bb.addPassenger(adult("Π1", AccommodationType.DECK)).addPassenger(adult("Π2", AccommodationType.DECK))
                .addPassenger(adult("Π3", AccommodationType.DECK)));
        var walletReq = new PaymentController.PaymentRequest(PaymentDetails.wallet(), false, "T", "Ο", null, null, null, false);
        expectFail("πληρωμή από πορτοφόλι με ανεπαρκές υπόλοιπο (" + w.getTotalAmount() + " > " + afterCancel + ")", () -> s.payments.pay("P00001", w.getBookingCode(), walletReq));
        s.bookings.abandon("P00001", w.getBookingCode());
        Booking small = book("P00001", "T103-20261230", bb -> bb.addPassenger(adult("Μικρή", AccommodationType.DECK)));
        Booking paid = s.payments.pay("P00001", small.getBookingCode(), walletReq).booking();
        check("πληρωμή από πορτοφόλι → CONFIRMED (33,50)", paid.getStatus() == BookingStatus.CONFIRMED && "WALLET".equals(paid.getPaymentProvider())
                && s.payments.walletBalance("P00001").compareTo(afterCancel.subtract(new BigDecimal("33.50"))) == 0);
        BigDecimal beforeRefund = s.payments.walletBalance("P00001");
        s.cancellations.confirm("P00001", small.getBookingCode(), null);
        check("ακύρωση κράτησης πληρωμένης με πορτοφόλι → πίσω στο πορτοφόλι (28,80)",
                s.payments.walletBalance("P00001").subtract(beforeRefund).compareTo(new BigDecimal("28.80")) == 0 && !s.cancellations.refundPending(small.getBookingCode()));
        check("ιστορικό πορτοφολιού: 3 κινήσεις", s.payments.walletHistory("P00001").size() == 3);
    }

    static PassengerData bedPassenger(String name, String gender) {
        return new PassengerData(name, LocalDate.of(1990, 1, 1), "ID" + Math.abs(name.hashCode() % 1000), gender, "GR", AccommodationType.CABIN_4BED_BED, DiscountType.NONE, null, false, false);
    }
    static void bedsInFourBedCabins() {
        section("Κρεβάτι σε 4κλινη ίδιου φύλου, Ιούλιο–Αύγουστο (FR-ADM-07)");
        s.admin.generateTrips(LocalDate.of(2027, 6, 30), LocalDate.of(2027, 7, 6), "T101");
        String jul = "T101-20270705", jun = "T101-20270630";
        expectFail("απενεργοποιημένη από τον διαχειριστή", () -> book("P00001", jul, bb -> bb.addPassenger(bedPassenger("Άννα", "F"))));
        s.admin.updateConfig(() -> s.ctx.cfg().setBedSaleEnabled(true));
        Trip t0 = s.ctx.db.trips.find(jul).orElseThrow();
        int cabins0 = t0.available(AccommodationType.CABIN_4BED), beds0 = t0.available(AccommodationType.CABIN_4BED_BED);
        Booking b = book("P00001", jul, bb -> bb.addPassenger(bedPassenger("Άννα", "F")).addPassenger(bedPassenger("Μαρία", "F")).addPassenger(bedPassenger("Νίκος", "M")));
        String a = b.getPassengerTickets().get(0).getSeatOrCabinNumber(), m = b.getPassengerTickets().get(1).getSeatOrCabinNumber(), n = b.getPassengerTickets().get(2).getSeatOrCabinNumber();
        check("Άννα & Μαρία στην ίδια καμπίνα (" + a + ", " + m + "), Νίκος σε άλλη (" + n + ")",
                a.split("/")[0].equals(m.split("/")[0]) && !n.split("/")[0].equals(a.split("/")[0]));
        check("τιμή κρεβατιού = ¼ × 260 = 65,00 (+1,50) → σύνολο 199,50", b.getTotalAmount().compareTo(new BigDecimal("199.50")) == 0);
        Trip t1 = s.ctx.db.trips.find(jul).orElseThrow();
        check("2 ολόκληρες καμπίνες λιγότερες, 3 κρεβάτια λιγότερα", t1.available(AccommodationType.CABIN_4BED) == cabins0 - 2
                && t1.available(AccommodationType.CABIN_4BED_BED) == beds0 - 3);
        pay("P00001", b.getBookingCode(), card("4000000000000002"));
        Booking c = book("P00001", jul, bb -> bb.addPassenger(bedPassenger("Ελένη", "F")));
        check("νέα γυναίκα → στην ήδη κοινή γυναικεία καμπίνα", c.getPassengerTickets().get(0).getSeatOrCabinNumber().startsWith(a.split("/")[0] + "/"));
        s.bookings.abandon("P00001", c.getBookingCode());
        s.cancellations.confirm("P00001", b.getBookingCode(), Set.of(b.getPassengerTickets().get(2).getTicketNumber()));
        Trip t2 = s.ctx.db.trips.find(jul).orElseThrow();
        check("ακύρωση του μόνου άνδρα → η καμπίνα του ξαναγίνεται ολόκληρη διαθέσιμη", t2.available(AccommodationType.CABIN_4BED) == cabins0 - 1
                && !t2.getOccupiedUnits().containsKey(n.split("/")[0]));
        expectFail("Ιούνιος: δεν διατίθεται ανά κρεβάτι", () -> book("P00001", jun, bb -> bb.addPassenger(bedPassenger("Ιούνιος", "F"))));
        expectFail("χωρίς φύλο", () -> book("P00001", jul, bb -> bb.addPassenger(bedPassenger("Χωρίς", null))));
        check("δήλωση πώλησης: οι 2 κοινές καμπίνες ως CABIN_4", s.ctx.db.salesEvents.findWhere(e -> e.getSailingId().equals(jul) && "SOLD".equals(e.getType())
                && e.getItems().getOrDefault("CABIN_4", 0) == 2 && !e.getItems().containsKey("BED_4")).size() == 1);
        s.admin.updateConfig(() -> s.ctx.cfg().setBedSaleEnabled(false));
    }

    static void simulationWithServicesDown() throws Exception {
        section("Προσομοίωση με μη διαθέσιμες εξωτερικές υπηρεσίες (απαίτηση 6, ΜΛΑ-04)");
        SimulationEngine e = SimulationEngine.getInstance();
        List<String> log = new CopyOnWriteArrayList<>();
        s.ctx.events.subscribe(ev -> { if (ev.type() == gr.tuc.tuclines.event.DomainEvent.Type.SIMULATION_LOG) log.add(ev.message()); });
        e.setStepDelayMillis(0);
        LocalDateTime a = LocalDateTime.of(2026, 12, 18, 12, 0), b = LocalDateTime.of(2026, 12, 19, 8, 0);
        e.start(a, b);
        long t0 = System.currentTimeMillis();
        while (e.isRunning() && System.currentTimeMillis() - t0 < 60000) Thread.sleep(100);
        check("ολοκληρώθηκε χωρίς τερματισμό: ώρα = λήξη (" + e.now() + ")", e.now().equals(b) && e.getMode() == SimulationEngine.Mode.FINISHED);
        check("ο κέρσορας λήψης ΔΕΝ προχώρησε (τα αιτήματα θα ζητηθούν ξανά)", e.getLastAgencyFetch().equals(a) && e.getLastWeatherFetch().equals(a));
        check("ειδοποίηση διαχειριστή για τη διακοπή καιρού (μία φορά)", s.ctx.db.notifications.findWhere(n -> n.messageBody().contains("Διακοπή υπηρεσίας καιρού")).size() == 1);
        Trip t = s.ctx.db.trips.find("T103-20261218").orElseThrow();
        check("τα χρονικά γεγονότα εκτελέστηκαν: T103-20261218 → " + t.getStatus(), t.getStatus() == TripStatus.COMPLETED);
        check("τα εκκρεμή αποτελέσματα πρακτορείων παραμένουν για αποστολή", !s.agencyRequests.unsentResults().isEmpty());
        check("αντίγραφο ασφαλείας πριν την προσομοίωση", Files.list(s.ctx.db.getDir().resolveSibling("backups")).findAny().isPresent());
    }

    // ---------------------------------------------------------------------------------------------
    static void section(String s) { System.out.println("\n▶ " + s); }
    static void check(String what, boolean ok) {
        if (ok) { passed++; System.out.println("  ✔ " + what); } else { failed++; System.out.println("  ✘ " + what); }
    }
    static void expectFail(String what, Runnable r) {
        try { r.run(); failed++; System.out.println("  ✘ αναμενόταν απόρριψη: " + what); }
        catch (RuntimeException e) { passed++; System.out.println("  ✔ απορρίφθηκε: " + what + " – " + e.getMessage()); }
    }
}
