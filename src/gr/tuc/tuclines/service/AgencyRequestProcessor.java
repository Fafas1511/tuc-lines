package gr.tuc.tuclines.service;

import gr.tuc.plh302.mock.SimpleJson;
import gr.tuc.tuclines.dao.Json;
import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.chain.*;
import gr.tuc.tuclines.service.policy.AgencyPriorityPolicy;
import gr.tuc.tuclines.service.policy.Policies;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Επεξεργασία αιτημάτων πρακτορείων (UC-21, FR-AGNC-01..09). Κάθε αίτημα:
 *  1. αγνοείται αν το requestId έχει ήδη επεξεργαστεί (ίδιο αίτημα σε δύο ανακτήσεις),
 *  2. ταξινομείται με την ενεργή πολιτική προτεραιότητας (Strategy),
 *  3. περνά την αλυσίδα ελέγχων του τύπου του (Chain of Responsibility),
 *  4. εκτελείται ΑΤΟΜΙΚΑ στη δική του συναλλαγή και παίρνει ακριβώς ένα αποτέλεσμα ACCEPTED/REJECTED με λόγο.
 * Τα αποτελέσματα μένουν «προς αποστολή» μέχρι να τα δεχτεί το Agency Service.
 */
public class AgencyRequestProcessor {
    private final ServiceContext ctx;
    private final InventoryService inventory;
    private final PricingService pricing;
    private final CancellationController cancellations;
    private final TicketFactory tickets = new TicketFactory();
    private final LedgerService ledger;

    public AgencyRequestProcessor(ServiceContext ctx, InventoryService inventory, PricingService pricing, CancellationController cancellations) {
        this.ctx = ctx; this.inventory = inventory; this.pricing = pricing; this.cancellations = cancellations;
        this.ledger = new LedgerService(ctx);
    }

    /** Αποθήκευση των νέων αιτημάτων (dedup με requestId). Επιστρέφει όσα είναι νέα. */
    public List<AgencyRequest> ingest(List<Map<String, Object>> raw) {
        return ctx.db.tx(() -> {
            List<AgencyRequest> fresh = new ArrayList<>();
            for (Map<String, Object> m : raw) {
                String id = Json.str(m, "requestId");
                if (ctx.db.agencyRequests.find(id).isPresent()) continue;
                LocalDateTime created;
                try { created = Json.dt(m, "createdAt"); } catch (RuntimeException e) { created = null; }
                AgencyRequest r = new AgencyRequest(id, Json.str(m, "agencyCode"), Json.str(m, "type"), Json.str(m, "agencyRef"), created, m);
                ctx.db.agencyRequests.save(r);
                fresh.add(r);
            }
            return fresh;
        });
    }

    /** Επεξεργασία όλων των εκκρεμών (μη επεξεργασμένων) αιτημάτων με τη σειρά της πολιτικής. */
    public List<AgencyRequest> processPending() {
        List<AgencyRequest> pending = ctx.db.read(() -> new ArrayList<>(ctx.db.agencyRequests.findWhere(r -> r.getProcessedAt() == null)));
        AgencyPriorityPolicy policy = Policies.priority();
        pending.sort(policy.comparator(
                code -> ctx.db.read(() -> ctx.db.agencies.find(code).map(Agency::isMajorAgency).orElse(false)),
                this::departureOf));
        List<AgencyRequest> deferred = new ArrayList<>(), done = new ArrayList<>();
        Set<String> refsReservedInBatch = new HashSet<>();
        for (AgencyRequest r : pending) if ("RESERVE".equals(r.getRequestType())) refsReservedInBatch.add(r.getAgencyCode() + "|" + r.getAgencyRef());
        for (AgencyRequest r : pending) {
            // ISSUE/CANCEL που αφορά δέσμευση του ίδιου βήματος η οποία δεν έχει ακόμη επεξεργαστεί: μετά τη RESERVE
            boolean dependsOnLater = !"RESERVE".equals(r.getRequestType()) && refsReservedInBatch.contains(r.getAgencyCode() + "|" + r.getAgencyRef())
                    && ctx.db.read(() -> ctx.db.bookings.findByAgencyRef(r.getAgencyCode(), r.getAgencyRef()).isEmpty());
            if (dependsOnLater) { deferred.add(r); continue; }
            process(r);
            done.add(r);
        }
        for (AgencyRequest r : deferred) { process(r); done.add(r); }
        return done;
    }

    private LocalDateTime departureOf(AgencyRequest r) {
        Map<String, Object> s = r.getPayload() == null ? null : Json.map(r.getPayload(), "sailing");
        if (s != null && s.get("departure") != null) {
            try { return LocalDateTime.parse(Json.str(s, "departure")); } catch (RuntimeException ignored) { }
        }
        return ctx.db.read(() -> ctx.db.bookings.findByAgencyRef(String.valueOf(r.getAgencyCode()), r.getAgencyRef())
                .flatMap(b -> ctx.db.trips.find(b.getTripId())).map(Trip::getDepartureDateTime).orElse(null));
    }

    void process(AgencyRequest r) {
        Map<String, Object> result;
        try {
            result = ctx.db.tx(() -> execute(r));
        } catch (RequestRejected | BusinessException e) {
            result = rejected(r, e.getMessage());
        } catch (RuntimeException e) {
            result = rejected(r, "Μη έγκυρο αίτημα: " + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : " – " + e.getMessage()));
        }
        Map<String, Object> res = result;
        ctx.db.tx(() -> {
            AgencyRequest stored = ctx.db.agencyRequests.find(r.getRequestId()).orElse(r);
            stored.setProcessedAt(ctx.now());
            stored.setApproved("ACCEPTED".equals(res.get("status")));
            stored.setRejectionReason(Json.str(res, "reason"));
            stored.setBookingCode(Json.str(res, "bookingCode"));
            stored.setResultJson(SimpleJson.write(res));
            stored.setResultPosted(false);
            ctx.db.agencyRequests.save(stored);
            ctx.publish(DomainEvent.of(DomainEvent.Type.AGENCY_REQUEST_PROCESSED, null, stored.getBookingCode(),
                    stored.getRequestId() + " " + stored.getRequestType() + " " + stored.getAgencyCode() + ": " + res.get("status")
                            + (stored.getRejectionReason() == null ? "" : " – " + stored.getRejectionReason())));
        });
    }

    private Map<String, Object> execute(AgencyRequest r) {
        AgencyRequestContext c = new AgencyRequestContext(r, ctx.now());
        if (r.getPayload() == null) throw new RequestRejected("Κενό αίτημα");
        return switch (String.valueOf(r.getRequestType())) {
            case "RESERVE" -> reserve(c);
            case "ISSUE" -> issue(c);
            case "CANCEL" -> cancel(c);
            case "SETTLEMENT" -> settle(c);
            default -> throw new RequestRejected("Άγνωστος τύπος αιτήματος " + r.getRequestType());
        };
    }

    // ------------------------------------------------------------------ RESERVE
    private Map<String, Object> reserve(AgencyRequestContext c) {
        AgencyRequestHandler.chain(new Handlers.KnownAgency(ctx.db), new Handlers.SailingAvailable(ctx.db),
                new Handlers.ReservationContent(ctx.db), new Handlers.Availability(inventory, pricing)).handle(c);
        Booking b = new Booking(ctx.newBookingCode());
        b.setTripId(c.trip.getTripId());
        b.setAgencyCode(c.agency.getAgencyCode());
        b.setAgencyRef(c.request.getAgencyRef());
        b.setSalesChannel(SalesChannel.AGENCY);
        b.setCreatedAt(ctx.now());
        b.setExpiresAt(c.holdUntil);
        int idx = 0;
        for (int li = 0; li < c.lines.size(); li++) {
            var l = c.lines.get(li);
            if (l.type().isCabin()) {
                for (int cab = 1; cab <= l.quantity(); cab++)
                    for (int o = 0; o < l.occupantsPerCabin(); o++)
                        b.getPassengerTickets().add(tickets.createPlaceholder(b.getBookingCode(), idx++, l.type(), li, cab, false));
            } else {
                for (int q = 0; q < l.quantity(); q++)
                    b.getPassengerTickets().add(tickets.createPlaceholder(b.getBookingCode(), idx++, l.type(), li, q + 1, false));
            }
        }
        for (int i = 0; i < c.infantsWithoutSeat; i++)
            b.getPassengerTickets().add(tickets.createPlaceholder(b.getBookingCode(), idx++, null, null, null, true));
        int vIdx = 0;
        for (var e : c.vehicles.entrySet())
            for (int q = 0; q < e.getValue(); q++)
                b.getVehicleTickets().add(tickets.createVehicleTicket(b.getBookingCode(), vIdx++, new VehicleData(e.getKey(), null, -1), null));
        inventory.allocate(c.trip, b, true);
        ctx.db.trips.save(c.trip);
        ctx.db.bookings.save(b);
        Map<String, Object> res = accepted(c.request, "Δέσμευση έως " + c.holdUntil.toString().replace('T', ' '));
        res.put("bookingCode", b.getBookingCode());
        res.put("walletBalance", Json.num(c.agency.getCurrentBalanceDebt().negate()));
        List<Object> assignments = new ArrayList<>();
        Set<String> seenCabin = new HashSet<>();
        for (PassengerTicket p : b.getPassengerTickets()) {
            if (p.isInfantWithoutSeat() || p.getSeatOrCabinNumber() == null) continue;
            if (p.getAccommodation().isCabin() && !seenCabin.add(p.getAccommodationIndex() + "/" + p.getCabinNo())) continue;
            Map<String, Object> a = Json.obj();
            a.put("accommodationIndex", p.getAccommodationIndex());
            a.put("unit", p.getCabinNo());
            a.put("seat", p.getSeatOrCabinNumber());
            assignments.add(a);
        }
        res.put("assignments", assignments);
        return res;
    }

    // ------------------------------------------------------------------ ISSUE
    private Map<String, Object> issue(AgencyRequestContext c) {
        AgencyRequestHandler.chain(new Handlers.KnownAgency(ctx.db), new Handlers.BookingRef(ctx.db, EnumSet.of(BookingStatus.PENDING_PAYMENT)),
                new Handlers.HoldStillValid(), new IssueData(tickets, pricing), new Handlers.CreditLimit()).handle(c);
        Booking b = c.booking;
        b.confirmPayment();
        b.setConfirmedAt(ctx.now());
        b.setPaymentMethod("AGENCY_WALLET");
        b.setTotalAmount(c.charge);
        Agency a = c.agency;
        a.setCurrentBalanceDebt(a.getCurrentBalanceDebt().add(c.charge));
        ctx.db.agencies.save(a);
        ctx.db.bookings.save(b);
        ledger.record(TransactionType.AGENCY_CHARGE, "AGENCY_WALLET", c.charge, b.getBookingCode(), a.getAgencyCode(), c.request.getRequestId(),
                "Έκδοση εισιτηρίων " + c.request.getAgencyRef() + " (προμήθεια " + a.getCommissionPercentage().stripTrailingZeros().toPlainString() + "%)");
        Map<String, Object> res = accepted(c.request, "Εκδόθηκαν " + b.allTickets().stream().filter(Ticket::isActive).count() + " εισιτήρια");
        res.put("bookingCode", b.getBookingCode());
        res.put("netAmount", Json.num(c.charge));
        res.put("walletBalance", Json.num(a.getCurrentBalanceDebt().negate()));
        List<Object> assignments = new ArrayList<>();
        for (PassengerTicket p : b.getPassengerTickets()) {
            if (p.getExternalIndex() == null) continue;
            Map<String, Object> x = Json.obj();
            x.put("passengerIndex", p.getExternalIndex());
            x.put("seat", p.isInfantWithoutSeat() ? null : p.getSeatOrCabinNumber());
            x.put("ticketNumber", p.getTicketNumber());
            assignments.add(x);
        }
        res.put("assignments", assignments);
        return res;
    }

    // ------------------------------------------------------------------ CANCEL
    private Map<String, Object> cancel(AgencyRequestContext c) {
        AgencyRequestHandler.chain(new Handlers.KnownAgency(ctx.db),
                new Handlers.BookingRef(ctx.db, EnumSet.of(BookingStatus.PENDING_PAYMENT, BookingStatus.CONFIRMED)), new CancelSelection()).handle(c);
        Set<String> nums = new HashSet<>();
        for (Ticket t : c.ticketsToCancel) nums.add(t.getTicketNumber());
        CancellationController.RefundPreview p = cancellations.compute(c.booking, nums, Policies.refund());
        cancellations.apply(c.booking, p, "Ακύρωση από πρακτορείο (" + c.request.getRequestId() + "). " + p.explanation(), false);
        Agency a = ctx.db.agencies.find(c.agency.getAgencyCode()).orElseThrow();
        Map<String, Object> res = accepted(c.request, p.explanation() + " – πίστωση " + p.total());
        res.put("bookingCode", c.booking.getBookingCode());
        res.put("netAmount", Json.num(p.total().negate()));
        res.put("walletBalance", Json.num(a.getCurrentBalanceDebt().negate()));
        return res;
    }

    // ------------------------------------------------------------------ SETTLEMENT
    private Map<String, Object> settle(AgencyRequestContext c) {
        AgencyRequestHandler.chain(new Handlers.KnownAgency(ctx.db), new Handlers.SettlementContent(ctx.db)).handle(c);
        Agency a = c.agency;
        a.setCurrentBalanceDebt(a.getCurrentBalanceDebt().subtract(c.settlementAmount));
        ctx.db.agencies.save(a);
        ledger.record(TransactionType.AGENCY_DEPOSIT, "BANK_TRANSFER", c.settlementAmount, null, a.getAgencyCode(), c.paymentReference,
                "Εξόφληση πρακτορείου " + a.getAgencyCode());
        Map<String, Object> res = accepted(c.request, "Καταχωρίστηκε εξόφληση " + c.settlementAmount + " €");
        res.put("netAmount", Json.num(c.settlementAmount.negate()));
        res.put("walletBalance", Json.num(a.getCurrentBalanceDebt().negate()));
        return res;
    }

    private Map<String, Object> accepted(AgencyRequest r, String reason) {
        Map<String, Object> m = Json.obj();
        m.put("requestId", r.getRequestId());
        m.put("status", "ACCEPTED");
        m.put("processedAt", iso(ctx.now()));
        m.put("reason", reason);
        return m;
    }
    private Map<String, Object> rejected(AgencyRequest r, String reason) {
        Map<String, Object> m = Json.obj();
        m.put("requestId", r.getRequestId());
        m.put("status", "REJECTED");
        m.put("processedAt", iso(ctx.now()));
        m.put("reason", reason == null || reason.isBlank() ? "Απόρριψη" : reason);
        return m;
    }
    static String iso(LocalDateTime t) { return t.withSecond(0).withNano(0) + ":00"; }

    /** Αποτελέσματα που δεν έχουν σταλεί ακόμη (ή απέτυχαν) – ξαναστέλνονται στο επόμενο βήμα. */
    public List<AgencyRequest> unsentResults() {
        return ctx.db.read(() -> ctx.db.agencyRequests.findWhere(r -> r.getProcessedAt() != null && !r.isResultPosted()).stream()
                .sorted(Comparator.comparing(AgencyRequest::getProcessedAt).thenComparing(AgencyRequest::getRequestId)).toList());
    }
}
