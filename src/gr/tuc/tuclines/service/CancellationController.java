package gr.tuc.tuclines.service;

import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.policy.Policies;
import gr.tuc.tuclines.service.policy.RefundPolicy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ακυρώσεις και επιστροφές (UC-07, UC-25, FR-CANC-01..06). Κοινή λογική για πελάτες και πρακτορεία. */
public class CancellationController {
    public record RefundLine(Ticket ticket, BigDecimal refund) { }
    public record RefundPreview(String bookingCode, List<RefundLine> lines, BigDecimal total, String explanation, boolean whole) { }

    private final ServiceContext ctx;
    private final InventoryService inventory;
    private final LedgerService ledger;
    private final PaymentController payments;
    /** Ισχύει μόνο κατά την εκτέλεση του confirm (υπό το κλείδωμα του DataStore). */
    private boolean walletRequested;

    public CancellationController(ServiceContext ctx, InventoryService inventory, PaymentController payments) {
        this.ctx = ctx; this.inventory = inventory; this.ledger = new LedgerService(ctx); this.payments = payments;
    }

    /** Βήμα 4 του UC-07: υπολογισμός και εμφάνιση του ποσού επιστροφής ΠΡΙΝ την οριστική ακύρωση (FR-CANC-03). */
    public RefundPreview preview(String customerId, String bookingCode, Set<String> ticketNumbers) {
        return ctx.db.read(() -> compute(load(customerId, bookingCode), ticketNumbers, Policies.refund()));
    }

    /** Βήμα 5–6: «Επιβεβαίωση Ακύρωσης». */
    public RefundPreview confirm(String customerId, String bookingCode, Set<String> ticketNumbers) {
        return confirm(customerId, bookingCode, ticketNumbers, false);
    }

    /** @param toWallet ο πελάτης επιλέγει πίστωση στο πορτοφόλι του (άμεσα) αντί για επιστροφή στο αρχικό μέσο (FR-CANC-07). */
    public RefundPreview confirm(String customerId, String bookingCode, Set<String> ticketNumbers, boolean toWallet) {
        RefundPreview p = ctx.db.tx(() -> {
            Booking b = load(customerId, bookingCode);
            RefundPreview pv = compute(b, ticketNumbers, Policies.refund());
            walletRequested = toWallet && !b.isAgencyBooking();
            try {
                apply(b, pv, "Ακύρωση από πελάτη. " + pv.explanation(), false);
            } finally {
                walletRequested = false;
            }
            return pv;
        });
        payments.settleRefunds(bookingCode);   // εκτέλεση της επιστροφής στον πάροχο, εκτός κλειδώματος
        return p;
    }
    /** Αν η επιστροφή εκκρεμεί ακόμη (ο πάροχος δεν απάντησε) – θα ξαναδοκιμαστεί αυτόματα. */
    public boolean refundPending(String bookingCode) {
        return ctx.db.read(() -> ctx.db.bookings.find(bookingCode).map(b -> b.getPendingRefundAmount().signum() > 0).orElse(false));
    }

    RefundPreview compute(Booking b, Set<String> ticketNumbers, RefundPolicy policy) {
        Trip trip = ctx.db.trips.find(b.getTripId()).orElseThrow();
        if (!b.isCancellable()) throw new BusinessException("Η κράτηση σε κατάσταση " + b.getStatus() + " δεν ακυρώνεται");
        if (trip.getStatus() == TripStatus.DEPARTED || trip.getStatus() == TripStatus.COMPLETED || trip.getStatus() == TripStatus.CANCELLED)
            throw new BusinessException("Το δρομολόγιο δεν επιτρέπει πλέον ακύρωση");
        List<Ticket> selected = new ArrayList<>();
        for (Ticket t : b.allTickets()) if (t.isActive() && (ticketNumbers == null || ticketNumbers.contains(t.getTicketNumber()))) selected.add(t);
        if (selected.isEmpty()) throw new BusinessException("Επιλέξτε τουλάχιστον έναν επιβάτη ή όχημα");
        validateSelection(b, selected, trip);
        boolean whole = selected.size() == b.allTickets().stream().filter(Ticket::isActive).count();
        if (b.getStatus() == BookingStatus.PENDING_PAYMENT) {
            List<RefundLine> lines = selected.stream().map(t -> new RefundLine(t, BigDecimal.ZERO.setScale(2))).toList();
            return new RefundPreview(b.getBookingCode(), lines, BigDecimal.ZERO.setScale(2), "Δεν έχει γίνει πληρωμή – αποδέσμευση θέσεων", whole);
        }
        RefundPolicy.Refund r = policy.evaluate(trip, ctx.now(), ctx.cfg().getFreeCancellationDelayMinutes());
        BigDecimal commissionKeep = commissionFactor(b);
        List<RefundLine> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Ticket t : selected) {
            BigDecimal amount = t.netFare().multiply(r.fareRate()).multiply(commissionKeep);
            if (r.serviceFeeRefunded()) amount = amount.add(t.serviceFee());
            amount = ServiceContext.money(amount);
            lines.add(new RefundLine(t, amount));
            total = total.add(amount);
        }
        return new RefundPreview(b.getBookingCode(), lines, ServiceContext.money(total), r.explanation(), whole);
    }

    /** Για πρακτορεία ο ναύλος χρεώθηκε μειωμένος κατά την προμήθεια· επιστρέφεται το αντίστοιχο καθαρό ποσό. */
    private BigDecimal commissionFactor(Booking b) {
        if (!b.isAgencyBooking()) return BigDecimal.ONE;
        Agency a = ctx.db.agencies.find(b.getAgencyCode()).orElseThrow();
        return BigDecimal.ONE.subtract(a.getCommissionPercentage().movePointLeft(2));
    }

    /** Καμπίνες μόνο ολόκληρες· όχημα δεν μένει χωρίς οδηγό· βρέφος χωρίς θέση δεν μένει χωρίς ενήλικο. */
    private void validateSelection(Booking b, List<Ticket> selected, Trip trip) {
        Set<String> sel = new java.util.HashSet<>();
        for (Ticket t : selected) sel.add(t.getTicketNumber());
        for (Ticket t : selected) {
            if (t instanceof PassengerTicket p && p.getAccommodation() != null && p.getAccommodation().isCabin() && p.getSeatOrCabinNumber() != null) {
                for (PassengerTicket o : b.activePassengers())
                    if (p.getSeatOrCabinNumber().equals(o.getSeatOrCabinNumber()) && !sel.contains(o.getTicketNumber()))
                        throw new BusinessException("Η καμπίνα " + p.getSeatOrCabinNumber() + " ακυρώνεται μόνο ολόκληρη: επιλέξτε όλους τους επιβάτες της (BR-07)");
            }
        }
        for (VehicleTicket v : b.activeVehicles()) {
            if (sel.contains(v.getTicketNumber()) || v.getDriverIndex() == null) continue;
            PassengerTicket d = b.getPassengerTickets().get(v.getDriverIndex());
            if (sel.contains(d.getTicketNumber()))
                throw new BusinessException("Ο επιβάτης " + d.getFullName() + " είναι οδηγός του οχήματος " + v.getLicensePlate() + ": ακυρώστε και το όχημα");
        }
        List<PassengerTicket> remaining = b.activePassengers().stream().filter(p -> !sel.contains(p.getTicketNumber())).toList();
        if (!remaining.isEmpty()) {
            java.time.LocalDate dep = trip.getDepartureDateTime().toLocalDate();
            boolean adult = remaining.stream().anyMatch(p -> p.isPlaceholder() || p.isAdultOn(dep));
            if (!adult) throw new BusinessException("Στην κράτηση πρέπει να παραμείνει τουλάχιστον ένας ενήλικος");
        }
    }

    /**
     * Εφαρμογή ακύρωσης: απενεργοποίηση εισιτηρίων, αποδέσμευση αποθέματος, επιστροφή χρημάτων (στο αρχικό μέσο
     * για πελάτες – FR-CANC-05 – ή πίστωση του wallet για πρακτορεία), καθολικό, γεγονός για ειδοποίηση/δήλωση.
     */
    void apply(Booking b, RefundPreview p, String reason, boolean byCompany) {
        Trip trip = ctx.db.trips.find(b.getTripId()).orElseThrow();
        List<String> ticketNos = new ArrayList<>();
        for (RefundLine l : p.lines()) {
            inventory.release(trip, l.ticket());
            l.ticket().setActive(false);
            ticketNos.add(l.ticket().getTicketNumber());
        }
        BigDecimal refund = p.total();
        if (refund.signum() > 0) {
            if (b.isAgencyBooking()) {
                Agency a = ctx.db.agencies.find(b.getAgencyCode()).orElseThrow();
                a.setCurrentBalanceDebt(a.getCurrentBalanceDebt().subtract(refund));
                ctx.db.agencies.save(a);
                ledger.record(TransactionType.AGENCY_CREDIT, "AGENCY_WALLET", refund, b.getBookingCode(), a.getAgencyCode(), null, reason);
            } else {
                if (walletRequested) payments.refundToWallet(b, refund, reason);   // άμεση πίστωση πορτοφολιού
                // Στο αρχικό μέσο πληρωμής μέσω του ίδιου παρόχου: καταγράφεται εδώ, εκτελείται εκτός κλειδώματος
                else payments.queueRefund(b, refund, reason);
            }
            b.setRefundedAmount(b.getRefundedAmount().add(refund));
        }
        boolean wasConfirmed = b.getStatus() != BookingStatus.PENDING_PAYMENT;
        if (b.allTickets().stream().noneMatch(Ticket::isActive)) b.cancel();
        else if (b.getStatus() == BookingStatus.CONFIRMED && b.allTickets().stream().filter(Ticket::isActive).allMatch(Ticket::isCheckedIn)) b.checkIn();
        ctx.db.trips.save(trip);
        ctx.db.bookings.save(b);
        if (wasConfirmed && !byCompany) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("refund", refund); data.put("tickets", ticketNos); data.put("partial", !p.whole());
            ctx.publish(new DomainEvent(DomainEvent.Type.BOOKING_CANCELLED, b.getTripId(), b.getBookingCode(), p.explanation(), data));
        }
    }

    /** UC-25: ακύρωση από την εταιρεία → επιστροφή 100% (ναύλος + τέλος) όλων των ενεργών κρατήσεων. */
    public List<String> refundAllForCancelledTrip(Trip trip, String reason) {
        List<String> affected = new ArrayList<>();
        RefundPolicy full = new RefundPolicy() {
            public Refund evaluate(Trip t, java.time.LocalDateTime now, int d) { return new Refund(BigDecimal.ONE, true, "Ακύρωση από την εταιρεία: επιστροφή 100%"); }
            public String name() { return "COMPANY"; }
        };
        for (Booking b : ctx.db.bookings.findByTrip(trip.getTripId())) {
            if (!b.isActive()) continue;
            List<Ticket> active = b.allTickets().stream().filter(Ticket::isActive).toList();
            if (active.isEmpty()) continue;
            List<RefundLine> lines = new ArrayList<>();
            BigDecimal total = BigDecimal.ZERO;
            boolean paid = b.getStatus() != BookingStatus.PENDING_PAYMENT;
            BigDecimal keep = commissionFactor(b);
            for (Ticket t : active) {
                BigDecimal amt = paid ? ServiceContext.money(t.netFare().multiply(keep).add(t.serviceFee())) : BigDecimal.ZERO.setScale(2);
                lines.add(new RefundLine(t, amt));
                total = total.add(amt);
            }
            RefundPreview p = new RefundPreview(b.getBookingCode(), lines, ServiceContext.money(total), full.evaluate(trip, null, 0).explanation(), true);
            // Για ήδη ακυρωμένο δρομολόγιο η compute() θα απέρριπτε – εφαρμόζουμε απευθείας
            apply(b, p, "Ακύρωση δρομολογίου: " + reason, true);
            affected.add(b.getBookingCode());
        }
        return affected;
    }

    private Booking load(String customerId, String code) {
        Booking b = ctx.db.bookings.find(code).orElseThrow(() -> new BusinessException("Άγνωστη κράτηση"));
        if (customerId != null && !customerId.equals(b.getCustomerId())) throw new BusinessException("Η κράτηση δεν ανήκει στον λογαριασμό σας");
        return b;
    }
}
