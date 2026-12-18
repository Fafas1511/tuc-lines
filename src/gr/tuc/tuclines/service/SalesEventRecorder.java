package gr.tuc.tuclines.service;

import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.event.DomainEventListener;
import gr.tuc.tuclines.model.*;

import java.util.Map;

/**
 * [PATTERN: Observer – ConcreteObserver] Κάθε πώληση/ακύρωση από το site δηλώνεται στο Agency Service (§3.4),
 * ώστε τα πρακτορεία να βλέπουν σωστή διαθεσιμότητα. Καταγράφεται τοπικά ως «προς αποστολή» (outbox) και
 * αποστέλλεται στο τέλος του βήματος· όσα αποτύχουν ξαναστέλνονται. Οι κρατήσεις πρακτορείων ΔΕΝ δηλώνονται.
 */
public class SalesEventRecorder implements DomainEventListener {
    private final ServiceContext ctx;
    public SalesEventRecorder(ServiceContext ctx) { this.ctx = ctx; }

    @Override public void onEvent(DomainEvent e) {
        if (e.type() != DomainEvent.Type.BOOKING_CONFIRMED && e.type() != DomainEvent.Type.BOOKING_CANCELLED) return;
        Booking b = ctx.db.bookings.find(e.bookingCode()).orElse(null);
        if (b == null || b.isAgencyBooking()) return;
        boolean sold = e.type() == DomainEvent.Type.BOOKING_CONFIRMED;
        SalesEvent ev = new SalesEvent(ctx.newId("SE"), ctx.now(), sold ? "SOLD" : "CANCELLED", b.getTripId(), "WEB");
        @SuppressWarnings("unchecked")
        java.util.List<String> cancelled = (java.util.List<String>) e.get("tickets");
        for (Ticket t : b.allTickets()) {
            boolean include = sold ? t.isActive() : cancelled != null && cancelled.contains(t.getTicketNumber());
            if (!include) continue;
            String cat;
            if (t instanceof VehicleTicket v) cat = v.getCategory().agencyCode;
            else {
                PassengerTicket p = (PassengerTicket) t;
                if (p.isInfantWithoutSeat()) continue;
                if (p.getAccommodation().isCabin() && !p.isWholeCabin()) continue;     // μια καμπίνα μετρά ως μία μονάδα
                if (p.getAccommodation().isSharedBed()) {
                    // Για το Agency Service μια κοινή καμπίνα μετρά ως μία CABIN_4 όταν ανοίγει· τα επιμέρους κρεβάτια δεν δηλώνονται
                    if (!sold || !p.isWholeCabin()) continue;
                    cat = AccommodationType.CABIN_4BED.agencyCode;
                } else cat = p.getAccommodation().agencyCode;
            }
            ev.getItems().merge(cat, 1, Integer::sum);
        }
        if (!ev.getItems().isEmpty()) ctx.db.salesEvents.save(ev);
    }

    public static Map<String, Object> toJson(SalesEvent e) {
        Map<String, Object> m = gr.tuc.tuclines.dao.Json.obj();
        m.put("eventId", e.getEventId());
        m.put("occurredAt", e.getOccurredAt().withNano(0).toString().length() == 16 ? e.getOccurredAt() + ":00" : e.getOccurredAt().withNano(0).toString());
        m.put("type", e.getType());
        m.put("sailingId", e.getSailingId());
        m.put("channel", e.getChannel());
        java.util.List<Object> items = new java.util.ArrayList<>();
        e.getItems().forEach((k, v) -> { Map<String, Object> i = gr.tuc.tuclines.dao.Json.obj(); i.put("category", k); i.put("quantity", v); items.add(i); });
        m.put("items", items);
        return m;
    }
}
