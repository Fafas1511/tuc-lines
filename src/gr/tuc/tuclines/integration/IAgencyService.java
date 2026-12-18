package gr.tuc.tuclines.integration;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * [PATTERN: Object Adapter – Target] Agency Service όπως το βλέπει το σύστημα. Η μορφή μηνυμάτων (camelCase JSON,
 * ISO ώρες, ορίσματα-κείμενο) κρύβεται στον adapter.
 */
public interface IAgencyService {
    record Fetch(List<Map<String, Object>> requests, int malformed) { }
    record PostReply(int stored, List<String> unknownIds, List<String> errors) { }

    Fetch fetchRequests(LocalDateTime from, LocalDateTime to) throws ServiceUnavailableException;
    PostReply postResults(List<Map<String, Object>> results) throws ServiceUnavailableException;
    PostReply postSalesEvents(List<Map<String, Object>> events) throws ServiceUnavailableException;
    List<Map<String, Object>> timetable(String startDate, String endDate) throws ServiceUnavailableException;
}
