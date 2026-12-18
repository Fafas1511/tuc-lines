package gr.tuc.tuclines.dao;

import gr.tuc.tuclines.model.Booking;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public class BookingDao extends JsonFileDao<Booking> {
    public BookingDao(Path file) { super(file, Codecs.BOOKING); }

    public List<Booking> findByCustomer(String customerId) {
        return findWhere(b -> customerId.equals(b.getCustomerId())).stream()
                .sorted(Comparator.comparing(Booking::getCreatedAt).reversed()).toList();
    }
    public List<Booking> findByTrip(String tripId) { return findWhere(b -> tripId.equals(b.getTripId())); }
    public Optional<Booking> findByAgencyRef(String agencyCode, String agencyRef) {
        return items.values().stream().filter(b -> agencyCode.equals(b.getAgencyCode()) && agencyRef != null && agencyRef.equals(b.getAgencyRef())).findFirst();
    }
    public Optional<Booking> findByTicketNumber(String ticketNumber) {
        return items.values().stream().filter(b -> b.allTickets().stream().anyMatch(t -> ticketNumber.equalsIgnoreCase(t.getTicketNumber()))).findFirst();
    }
    public boolean codeExists(String code) { return items.containsKey(code); }
    /** Το Booking είναι μεταβλητό· μετά από αλλαγή σε αντικείμενο που ήδη υπάρχει αρκεί να σημειωθεί ως dirty. */
    public void update(Booking b) { save(b); }
}
