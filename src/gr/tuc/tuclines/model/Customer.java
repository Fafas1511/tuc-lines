package gr.tuc.tuclines.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** «entity» Εγγεγραμμένος πελάτης και τα αποθηκευμένα στοιχεία του προφίλ του. */
public class Customer {
    private final String customerId;
    private String fullName, email, mobilePhone, passwordHash, residentIsland;
    private LocalDate birthDate, blockedUntilDate;
    private NotificationChannel preferredChannel = NotificationChannel.EMAIL;
    /** Χρονικές στιγμές λήξης 15λεπτων δεσμεύσεων, για τον κανόνα κατάχρησης (BR-11). */
    private final List<LocalDateTime> expiredBookingTimes = new ArrayList<>();
    private final List<SavedPassenger> savedPassengers = new ArrayList<>();
    private final List<SavedVehicle> savedVehicles = new ArrayList<>();
    private final List<SavedPaymentMethod> savedPaymentMethods = new ArrayList<>();
    private BillingProfile billingProfile;
    /** Υπόλοιπο ηλεκτρονικού πορτοφολιού (FR-CANC-07)· κάθε μεταβολή έχει κίνηση WALLET_CREDIT/WALLET_DEBIT στο καθολικό. */
    private java.math.BigDecimal walletBalance = java.math.BigDecimal.ZERO.setScale(2);

    public Customer(String customerId, String fullName, String email) { this.customerId = customerId; this.fullName = fullName; this.email = email; }

    public String getCustomerId() { return customerId; }
    public String getFullName() { return fullName; }
    public void setFullName(String n) { fullName = n; }
    public String getEmail() { return email; }
    public void setEmail(String e) { email = e; }
    public String getMobilePhone() { return mobilePhone; }
    public void setMobilePhone(String m) { mobilePhone = m; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String h) { passwordHash = h; }
    public boolean hasAccount() { return passwordHash != null && !passwordHash.isEmpty(); }
    public String getResidentIsland() { return residentIsland; }
    public void setResidentIsland(String r) { residentIsland = r; }
    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate b) { birthDate = b; }
    public LocalDate getBlockedUntilDate() { return blockedUntilDate; }
    public void setBlockedUntilDate(LocalDate d) { blockedUntilDate = d; }
    public NotificationChannel getPreferredChannel() { return preferredChannel; }
    public void setPreferredChannel(NotificationChannel c) { preferredChannel = c; }
    public List<LocalDateTime> getExpiredBookingTimes() { return expiredBookingTimes; }
    public List<SavedPassenger> getSavedPassengers() { return savedPassengers; }
    public List<SavedVehicle> getSavedVehicles() { return savedVehicles; }
    public List<SavedPaymentMethod> getSavedPaymentMethods() { return savedPaymentMethods; }
    public BillingProfile getBillingProfile() { return billingProfile; }
    public void setBillingProfile(BillingProfile b) { billingProfile = b; }
    public java.math.BigDecimal getWalletBalance() { return walletBalance; }
    public void setWalletBalance(java.math.BigDecimal b) { walletBalance = b; }
    public boolean isBlockedOn(LocalDate d) { return blockedUntilDate != null && !d.isAfter(blockedUntilDate); }
    @Override public String toString() { return fullName + " <" + email + ">"; }
}
