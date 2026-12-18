package gr.tuc.tuclines.model;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** Δήλωση πώλησης/ακύρωσης εκτός πρακτορείων προς το Agency Service (outbox, ξαναστέλνεται μέχρι να γίνει δεκτή). */
public class SalesEvent {
    private final String eventId, type, sailingId, channel;
    private final LocalDateTime occurredAt;
    private final Map<String, Integer> items = new LinkedHashMap<>();
    private boolean posted;

    public SalesEvent(String eventId, LocalDateTime occurredAt, String type, String sailingId, String channel) {
        this.eventId = eventId; this.occurredAt = occurredAt; this.type = type; this.sailingId = sailingId; this.channel = channel;
    }
    public String getEventId() { return eventId; }
    public LocalDateTime getOccurredAt() { return occurredAt; }
    public String getType() { return type; }
    public String getSailingId() { return sailingId; }
    public String getChannel() { return channel; }
    public Map<String, Integer> getItems() { return items; }
    public boolean isPosted() { return posted; }
    public void setPosted(boolean p) { posted = p; }
}
