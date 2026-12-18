package gr.tuc.tuclines.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;

/** «entity» Εισιτήριο επιβάτη. */
public class PassengerTicket extends Ticket {
    private String fullName, idOrPassportNumber, gender, nationality, seatOrCabinNumber, discountDocNumber;
    private LocalDate birthDate;
    private AccommodationType accommodation;
    /** Το εισιτήριο που «φέρει» την τιμή της καμπίνας (οι καμπίνες χρεώνονται ως ενιαία μονάδα, FR-PRIC-02). */
    private boolean wholeCabin, infantWithoutSeat, requiresWheelchair;
    private DiscountType discountType = DiscountType.NONE;
    private BigDecimal serviceFee = BigDecimal.ZERO;
    /** Γραμμή δέσμευσης πρακτορείου (accommodationIndex) και αριθμός καμπίνας της γραμμής (cabinNo). */
    private Integer accommodationIndex, cabinNo;

    public PassengerTicket(String bookingCode, int index) { super(bookingCode, index); }

    public String getFullName() { return fullName; }
    public void setFullName(String n) { fullName = n; }
    public String getIdOrPassportNumber() { return idOrPassportNumber; }
    public void setIdOrPassportNumber(String i) { idOrPassportNumber = i; }
    public String getGender() { return gender; }
    public void setGender(String g) { gender = g; }
    public String getNationality() { return nationality; }
    public void setNationality(String n) { nationality = n; }
    public String getSeatOrCabinNumber() { return seatOrCabinNumber; }
    public void setSeatOrCabinNumber(String s) { seatOrCabinNumber = s; }
    public String getDiscountDocNumber() { return discountDocNumber; }
    public void setDiscountDocNumber(String d) { discountDocNumber = d; }
    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate b) { birthDate = b; }
    public AccommodationType getAccommodation() { return accommodation; }
    public void setAccommodation(AccommodationType a) { accommodation = a; }
    public boolean isWholeCabin() { return wholeCabin; }
    public void setWholeCabin(boolean w) { wholeCabin = w; }
    public boolean isInfantWithoutSeat() { return infantWithoutSeat; }
    public void setInfantWithoutSeat(boolean i) { infantWithoutSeat = i; }
    public boolean isRequiresWheelchair() { return requiresWheelchair; }
    public void setRequiresWheelchair(boolean r) { requiresWheelchair = r; }
    public DiscountType getDiscountType() { return discountType; }
    public void setDiscountType(DiscountType d) { discountType = d; }
    public void setServiceFee(BigDecimal f) { serviceFee = f; }
    @Override public BigDecimal serviceFee() { return serviceFee; }
    public Integer getAccommodationIndex() { return accommodationIndex; }
    public void setAccommodationIndex(Integer i) { accommodationIndex = i; }
    public Integer getCabinNo() { return cabinNo; }
    public void setCabinNo(Integer c) { cabinNo = c; }

    public int ageOn(LocalDate d) { return birthDate == null ? 30 : Period.between(birthDate, d).getYears(); }
    public boolean isAdultOn(LocalDate d) { return ageOn(d) >= 18; }
    /** Θέση που κρατήθηκε από πρακτορείο αλλά δεν έχει ακόμη στοιχεία επιβάτη. */
    public boolean isPlaceholder() { return fullName == null || fullName.isBlank(); }

    @Override public String describe() {
        String where = infantWithoutSeat ? "Βρέφος χωρίς θέση" : accommodation.label + (seatOrCabinNumber == null ? "" : " " + seatOrCabinNumber);
        return (isPlaceholder() ? "(χωρίς στοιχεία)" : fullName) + " – " + where;
    }
}
