package gr.tuc.tuclines.service.policy;

import gr.tuc.tuclines.model.AgencyRequest;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * [PATTERN: Strategy] Σειρά επεξεργασίας των αιτημάτων πρακτορείων μέσα σε ένα βήμα (BR-08, FR-AGNC-10).
 * Όλες οι πολιτικές σπάνε τις ισοπαλίες με createdAt και requestId, ώστε η σειρά να είναι πάντα ντετερμινιστική.
 */
public interface AgencyPriorityPolicy {
    Comparator<AgencyRequest> comparator(Predicate<String> isMajorAgency, Function<AgencyRequest, LocalDateTime> departureOf);
    String name();

    Comparator<AgencyRequest> TIE = Comparator.comparing(AgencyRequest::getReceivedAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(AgencyRequest::getRequestId);

    AgencyPriorityPolicy FIFO = new AgencyPriorityPolicy() {
        public Comparator<AgencyRequest> comparator(Predicate<String> major, Function<AgencyRequest, LocalDateTime> dep) { return TIE; }
        public String name() { return "FIFO"; }
    };
    AgencyPriorityPolicy MAJOR_AGENCIES_FIRST = new AgencyPriorityPolicy() {
        public Comparator<AgencyRequest> comparator(Predicate<String> major, Function<AgencyRequest, LocalDateTime> dep) {
            return Comparator.<AgencyRequest, Boolean>comparing(r -> !major.test(r.getAgencyCode())).thenComparing(TIE);
        }
        public String name() { return "MAJOR_FIRST"; }
    };
    AgencyPriorityPolicy NEAREST_DEPARTURE_FIRST = new AgencyPriorityPolicy() {
        public Comparator<AgencyRequest> comparator(Predicate<String> major, Function<AgencyRequest, LocalDateTime> dep) {
            return Comparator.comparing(dep, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(TIE);
        }
        public String name() { return "NEAREST_DEPARTURE"; }
    };
}
