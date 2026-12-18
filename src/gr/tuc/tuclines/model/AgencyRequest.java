package gr.tuc.tuclines.model;

import java.time.LocalDateTime;
import java.util.Map;

/** «entity» Αίτημα πρακτορείου όπως ελήφθη από το Agency Service, μαζί με το αποτέλεσμα της επεξεργασίας του. */
public class AgencyRequest {
    private final String requestId, agencyCode, requestType, agencyRef;
    private final LocalDateTime receivedAt;
    private final Map<String, Object> payload;
    private LocalDateTime processedAt;
    private Boolean approved;
    private String rejectionReason, bookingCode, resultJson;
    private boolean resultPosted;

    public AgencyRequest(String requestId, String agencyCode, String requestType, String agencyRef, LocalDateTime receivedAt, Map<String, Object> payload) {
        this.requestId = requestId; this.agencyCode = agencyCode; this.requestType = requestType; this.agencyRef = agencyRef;
        this.receivedAt = receivedAt; this.payload = payload;
    }
    public String getRequestId() { return requestId; }
    public String getAgencyCode() { return agencyCode; }
    public String getRequestType() { return requestType; }
    public String getAgencyRef() { return agencyRef; }
    public LocalDateTime getReceivedAt() { return receivedAt; }
    public Map<String, Object> getPayload() { return payload; }
    public LocalDateTime getProcessedAt() { return processedAt; }
    public void setProcessedAt(LocalDateTime t) { processedAt = t; }
    public Boolean getApproved() { return approved; }
    public void setApproved(Boolean a) { approved = a; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String r) { rejectionReason = r; }
    public String getBookingCode() { return bookingCode; }
    public void setBookingCode(String b) { bookingCode = b; }
    public String getResultJson() { return resultJson; }
    public void setResultJson(String r) { resultJson = r; }
    public boolean isResultPosted() { return resultPosted; }
    public void setResultPosted(boolean p) { resultPosted = p; }
}
