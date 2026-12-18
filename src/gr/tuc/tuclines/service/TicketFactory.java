package gr.tuc.tuclines.service;

import gr.tuc.tuclines.model.PassengerTicket;
import gr.tuc.tuclines.model.VehicleTicket;

/**
 * [PATTERN: Factory Method – Creator] Δημιουργία εισιτηρίων. Ο BookingBuilder και ο AgencyRequestProcessor
 * ζητούν εισιτήρια χωρίς να ξέρουν πώς αρχικοποιούνται (αριθμοδότηση, προεπιλογές, κανόνες βρεφών)·
 * έτσι οι δύο δρόμοι δημιουργίας (site / πρακτορείο) παράγουν πάντα συνεπή εισιτήρια.
 */
public class TicketFactory {
    public PassengerTicket createPassengerTicket(String bookingCode, int index, PassengerData d) {
        PassengerTicket t = new PassengerTicket(bookingCode, index);
        t.setTicketNumber(passengerNumber(bookingCode, index));
        fill(t, d);
        return t;
    }
    /** Θέση που κρατά ένα πρακτορείο με RESERVE· τα στοιχεία συμπληρώνονται στο ISSUE με {@link #fill}. */
    public PassengerTicket createPlaceholder(String bookingCode, int index, gr.tuc.tuclines.model.AccommodationType acc,
                                             Integer accommodationIndex, Integer cabinNo, boolean infantWithoutSeat) {
        PassengerTicket t = new PassengerTicket(bookingCode, index);
        t.setTicketNumber(passengerNumber(bookingCode, index));
        t.setAccommodation(acc);
        t.setAccommodationIndex(accommodationIndex);
        t.setCabinNo(cabinNo);
        t.setInfantWithoutSeat(infantWithoutSeat);
        return t;
    }
    public void fill(PassengerTicket t, PassengerData d) {
        t.setFullName(d.fullName().trim());
        t.setBirthDate(d.birthDate());
        t.setIdOrPassportNumber(d.idOrPassport());
        t.setGender(d.gender());
        t.setNationality(d.nationality());
        if (d.accommodation() != null) t.setAccommodation(d.accommodation());
        t.setDiscountType(d.discount() == null ? gr.tuc.tuclines.model.DiscountType.NONE : d.discount());
        t.setDiscountDocNumber(d.discountDoc());
        t.setRequiresWheelchair(d.wheelchair());
        t.setInfantWithoutSeat(d.infantWithoutSeat());
    }
    public VehicleTicket createVehicleTicket(String bookingCode, int index, VehicleData d, PassengerTicket driver) {
        VehicleTicket v = new VehicleTicket(bookingCode, index);
        v.setTicketNumber(bookingCode + "-V" + (index + 1));
        v.setCategory(d.category());
        v.setLicensePlate(d.licensePlate() == null ? null : d.licensePlate().trim().toUpperCase());
        v.setDriverIndex(driver == null ? null : driver.getIndex());
        return v;
    }
    private static String passengerNumber(String code, int index) { return code + "-P" + (index + 1); }
}
