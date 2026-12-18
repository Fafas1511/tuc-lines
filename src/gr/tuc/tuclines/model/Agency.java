package gr.tuc.tuclines.model;

import java.math.BigDecimal;

/** «entity» Συνεργαζόμενο πρακτορείο με λογαριασμό (wallet) και πιστωτικό όριο (BR-08). */
public class Agency {
    private final String agencyCode;
    private String name, vatNumber, email, phone;
    private BigDecimal creditLimit, currentBalanceDebt = BigDecimal.ZERO.setScale(2), commissionPercentage;
    private boolean majorAgency;

    public Agency(String agencyCode, String name) { this.agencyCode = agencyCode; this.name = name; }
    public String getAgencyCode() { return agencyCode; }
    public String getName() { return name; }
    public void setName(String n) { name = n; }
    public String getVatNumber() { return vatNumber; }
    public void setVatNumber(String v) { vatNumber = v; }
    public String getEmail() { return email; }
    public void setEmail(String e) { email = e; }
    public String getPhone() { return phone; }
    public void setPhone(String p) { phone = p; }
    public BigDecimal getCreditLimit() { return creditLimit; }
    public void setCreditLimit(BigDecimal c) { creditLimit = c; }
    public BigDecimal getCurrentBalanceDebt() { return currentBalanceDebt; }
    public void setCurrentBalanceDebt(BigDecimal d) { currentBalanceDebt = d; }
    public BigDecimal getCommissionPercentage() { return commissionPercentage; }
    public void setCommissionPercentage(BigDecimal c) { commissionPercentage = c; }
    public boolean isMajorAgency() { return majorAgency; }
    public void setMajorAgency(boolean m) { majorAgency = m; }
    /** Derived: /availableCredit. */
    public BigDecimal getAvailableCredit() { return creditLimit.subtract(currentBalanceDebt); }
    @Override public String toString() { return name + " (" + agencyCode + ")"; }
}
