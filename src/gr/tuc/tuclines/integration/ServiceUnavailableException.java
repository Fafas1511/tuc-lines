package gr.tuc.tuclines.integration;

/**
 * Η εξωτερική υπηρεσία δεν απάντησε σωστά μετά από όλες τις προσπάθειες (transient) ή απάντησε με σφάλμα 4xx
 * (μόνιμο). Για τα μόνιμα σφάλματα κρατούνται ο κωδικός HTTP και το σώμα (π.χ. απόρριψη κάρτας 402 του PelagosPay).
 */
public class ServiceUnavailableException extends Exception {
    private final boolean transientFailure;
    private final int status;
    private final String body;

    public ServiceUnavailableException(String msg, boolean transientFailure) { this(msg, transientFailure, -1, null); }
    public ServiceUnavailableException(String msg, boolean transientFailure, int status, String body) {
        super(msg);
        this.transientFailure = transientFailure; this.status = status; this.body = body;
    }
    public boolean isTransientFailure() { return transientFailure; }
    public int getStatus() { return status; }
    public String getBody() { return body; }
}
