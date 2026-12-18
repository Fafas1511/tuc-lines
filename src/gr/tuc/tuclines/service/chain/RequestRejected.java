package gr.tuc.tuclines.service.chain;

/** Απόρριψη αιτήματος πρακτορείου με αιτιολογία (επιστρέφεται ως REJECTED + reason). */
public class RequestRejected extends RuntimeException {
    public RequestRejected(String reason) { super(reason); }
}
