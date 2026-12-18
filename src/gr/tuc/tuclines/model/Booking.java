package gr.tuc.tuclines.model;

import gr.tuc.tuclines.model.state.BookingState;
import gr.tuc.tuclines.model.state.PendingPaymentState;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * «entity» Κράτηση: αφορά ακριβώς ένα δρομολόγιο και ανήκει είτε σε πελάτη είτε σε πρακτορείο.
 * [PATTERN: State – Context] Οι μεταβάσεις (πληρωμή, λήξη, check-in, ακύρωση) ανατίθενται στο currentState.
 */
public class Booking {
    private final String bookingCode;
    private String tripId, customerId, agencyCode, agencyRef, promoCode, invoiceOrReceipt = "RECEIPT", paymentMethod,
            paymentReference, billingName, billingAddress, billingVat, billingCompany, billingTaxOffice;
    private LocalDateTime createdAt, expiresAt, confirmedAt;
    private BookingState currentState = PendingPaymentState.INSTANCE;
    private SalesChannel salesChannel = SalesChannel.WEB;
    private BigDecimal totalAmount = BigDecimal.ZERO, refundedAmount = BigDecimal.ZERO;
    // --- Πληρωμή μέσω παρόχου ---
    /** Πάροχος της αρχικής χρέωσης (PELAGOS/ERMIS) – οι επιστροφές γίνονται πάντα στον ίδιο. */
    private String paymentProvider;
    /** Αύξων αριθμός προσπάθειας πληρωμής: το κλειδί επανάληψης αλλάζει ΜΟΝΟ μετά από οριστική απόρριψη. */
    private int paymentAttempt = 1;
    /** Συναλλαγή IRIS που περιμένει έγκριση από τον πελάτη (polling). */
    private String pendingPaymentId;
    private LocalDateTime pendingPaymentSince;
    /** Επιστροφή που οφείλεται αλλά δεν έχει εκτελεστεί ακόμη στον πάροχο (ξαναδοκιμάζεται αυτόματα). */
    private BigDecimal pendingRefundAmount = BigDecimal.ZERO;
    private String pendingRefundReason, refundError;
    private int refundSeq;
    private final List<PassengerTicket> passengerTickets = new ArrayList<>();
    private final List<VehicleTicket> vehicleTickets = new ArrayList<>();

    public Booking(String bookingCode) { this.bookingCode = bookingCode; }

    // ------------------------------------------------------------------ State
    public BookingState getCurrentState() { return currentState; }
    public BookingStatus getStatus() { return currentState.status(); }
    public void changeState(BookingState s) { currentState = s; }
    public void confirmPayment() { currentState.confirmPayment(this); }
    public void expire() { currentState.expire(this); }
    public void checkIn() { currentState.checkIn(this); }
    public void cancel() { currentState.cancel(this); }
    public void markNoShow() { currentState.markNoShow(this); }
    public void complete() { currentState.complete(this); }
    public boolean isCancellable() { return currentState.isCancellable(); }
    public boolean isActive() { return currentState.isActive(); }

    public List<Ticket> allTickets() {
        List<Ticket> r = new ArrayList<>(passengerTickets);
        r.addAll(vehicleTickets);
        return r;
    }
    public List<PassengerTicket> activePassengers() { return passengerTickets.stream().filter(Ticket::isActive).toList(); }
    public List<VehicleTicket> activeVehicles() { return vehicleTickets.stream().filter(Ticket::isActive).toList(); }
    public boolean isAgencyBooking() { return agencyCode != null; }

    public String getBookingCode() { return bookingCode; }
    public String getTripId() { return tripId; }
    public void setTripId(String t) { tripId = t; }
    public String getCustomerId() { return customerId; }
    public void setCustomerId(String c) { customerId = c; }
    public String getAgencyCode() { return agencyCode; }
    public void setAgencyCode(String a) { agencyCode = a; }
    public String getAgencyRef() { return agencyRef; }
    public void setAgencyRef(String a) { agencyRef = a; }
    public String getPromoCode() { return promoCode; }
    public void setPromoCode(String p) { promoCode = p; }
    public String getInvoiceOrReceipt() { return invoiceOrReceipt; }
    public void setInvoiceOrReceipt(String i) { invoiceOrReceipt = i; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String p) { paymentMethod = p; }
    public String getPaymentReference() { return paymentReference; }
    public void setPaymentReference(String p) { paymentReference = p; }
    public String getBillingName() { return billingName; }
    public void setBillingName(String b) { billingName = b; }
    public String getBillingAddress() { return billingAddress; }
    public void setBillingAddress(String b) { billingAddress = b; }
    public String getBillingVat() { return billingVat; }
    public void setBillingVat(String b) { billingVat = b; }
    public String getBillingCompany() { return billingCompany; }
    public void setBillingCompany(String b) { billingCompany = b; }
    public String getBillingTaxOffice() { return billingTaxOffice; }
    public void setBillingTaxOffice(String b) { billingTaxOffice = b; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime c) { createdAt = c; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime e) { expiresAt = e; }
    public LocalDateTime getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(LocalDateTime c) { confirmedAt = c; }
    public SalesChannel getSalesChannel() { return salesChannel; }
    public void setSalesChannel(SalesChannel s) { salesChannel = s; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal t) { totalAmount = t; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public void setRefundedAmount(BigDecimal r) { refundedAmount = r; }
    public String getPaymentProvider() { return paymentProvider; }
    public void setPaymentProvider(String p) { paymentProvider = p; }
    public int getPaymentAttempt() { return paymentAttempt; }
    public void setPaymentAttempt(int a) { paymentAttempt = a; }
    public String getPendingPaymentId() { return pendingPaymentId; }
    public void setPendingPaymentId(String p) { pendingPaymentId = p; }
    public LocalDateTime getPendingPaymentSince() { return pendingPaymentSince; }
    public void setPendingPaymentSince(LocalDateTime t) { pendingPaymentSince = t; }
    public BigDecimal getPendingRefundAmount() { return pendingRefundAmount; }
    public void setPendingRefundAmount(BigDecimal a) { pendingRefundAmount = a; }
    public String getPendingRefundReason() { return pendingRefundReason; }
    public void setPendingRefundReason(String r) { pendingRefundReason = r; }
    public String getRefundError() { return refundError; }
    public void setRefundError(String e) { refundError = e; }
    public int getRefundSeq() { return refundSeq; }
    public void setRefundSeq(int s) { refundSeq = s; }
    public List<PassengerTicket> getPassengerTickets() { return passengerTickets; }
    public List<VehicleTicket> getVehicleTickets() { return vehicleTickets; }
}
