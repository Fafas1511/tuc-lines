package gr.tuc.tuclines.model;

import java.math.BigDecimal;

/** Αφηρημένο εισιτήριο (Product του Factory Method – βλ. TicketFactory). */
public abstract class Ticket {
    private String ticketNumber;
    private final String bookingCode;
    /** Θέση του εισιτηρίου στη λίστα της κράτησης (ίδιος αριθμός με τα passengerIndex/vehicleIndex του Agency Service). */
    private final int index;
    private BigDecimal baseFare = BigDecimal.ZERO, discountAmount = BigDecimal.ZERO;
    private boolean checkedIn, active = true;
    /** Δείκτης του επιβάτη/οχήματος στα μηνύματα του πρακτορείου (passengerIndex/vehicleIndex), αν διαφέρει. */
    private Integer externalIndex;

    protected Ticket(String bookingCode, int index) { this.bookingCode = bookingCode; this.index = index; }

    public String getTicketNumber() { return ticketNumber; }
    public void setTicketNumber(String t) { ticketNumber = t; }
    public String getBookingCode() { return bookingCode; }
    public int getIndex() { return index; }
    public BigDecimal getBaseFare() { return baseFare; }
    public void setBaseFare(BigDecimal f) { baseFare = f; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal d) { discountAmount = d; }
    public boolean isCheckedIn() { return checkedIn; }
    public void setCheckedIn(boolean c) { checkedIn = c; }
    public boolean isActive() { return active; }
    public Integer getExternalIndex() { return externalIndex; }
    public void setExternalIndex(Integer i) { externalIndex = i; }
    public void setActive(boolean a) { active = a; }
    /** Καθαρός ναύλος (χωρίς τέλος υπηρεσίας). */
    public BigDecimal netFare() { return baseFare.subtract(discountAmount); }
    public BigDecimal serviceFee() { return BigDecimal.ZERO; }
    public BigDecimal total() { return netFare().add(serviceFee()); }
    public abstract String describe();
}
