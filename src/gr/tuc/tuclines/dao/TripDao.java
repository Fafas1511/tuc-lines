package gr.tuc.tuclines.dao;

import gr.tuc.tuclines.model.Trip;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

/** DAO δρομολογίων με ερωτήματα πεδίου. */
public class TripDao extends JsonFileDao<Trip> {
    public TripDao(Path file) { super(file, Codecs.TRIP); }

    public List<Trip> findByPortsAndDates(String from, String to, LocalDate d1, LocalDate d2) {
        return findWhere(t -> t.getFromPort().equals(from) && t.getToPort().equals(to)
                && !t.getDepartureDateTime().toLocalDate().isBefore(d1) && !t.getDepartureDateTime().toLocalDate().isAfter(d2))
                .stream().sorted(Comparator.comparing(Trip::getDepartureDateTime)).toList();
    }
    public List<Trip> findDepartingBetween(LocalDateTime a, LocalDateTime b) {
        return findWhere(t -> !t.getDepartureDateTime().isBefore(a) && t.getDepartureDateTime().isBefore(b))
                .stream().sorted(Comparator.comparing(Trip::getDepartureDateTime)).toList();
    }
    public List<Trip> findByShip(String shipCode) { return findWhere(t -> shipCode.equals(t.getShipCode())); }
}
