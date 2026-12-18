package gr.tuc.tuclines.service;

import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.dao.DataStore;
import gr.tuc.tuclines.model.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Υπολογισμός ναύλων και εκπτώσεων (UC-10, BR-04/05/06).
 * - Βασικός ναύλος από τον τιμοκατάλογο της γραμμής και της περιόδου (Υψηλή/Χαμηλή) της ημερομηνίας αναχώρησης.
 * - Καμπίνα: ενιαία τιμή, χρεώνεται μία φορά (στο εισιτήριο με wholeCabin)· οι κατηγορικές εκπτώσεις δεν
 *   εφαρμόζονται στην καμπίνα, μόνο ο κωδικός προσφοράς.
 * - Ισχύει μόνο η 1 συμφερότερη έκπτωση ή ο κωδικός· εξαίρεση οι Μόνιμοι Κάτοικοι (30% και μετά ο κωδικός).
 * - Τέλος υπηρεσίας ανά επιβάτη (όχι οχήματα ή βρέφη χωρίς θέση), χωρίς εκπτώσεις.
 */
public class PricingService {
    private final DataStore db;
    public PricingService(DataStore db) { this.db = db; }

    /** Διάθεση 4κλινης ανά κρεβάτι: μόνο αν την ενεργοποίησε ο διαχειριστής, Ιούλιο–Αύγουστο (FR-ADM-07). */
    public static boolean bedSaleOpen(Trip trip) {
        int month = trip.getDepartureDateTime().getMonthValue();
        return CompanyConfig.getInstance().isBedSaleEnabled() && (month == 7 || month == 8) && trip.capacity(AccommodationType.CABIN_4BED) > 0;
    }

    public BigDecimal tariff(Trip trip, String category) {
        if (AccommodationType.CABIN_4BED_BED.name().equals(category))   // ¼ της τιμής της 4κλινης, στρογγυλοποίηση προς τα πάνω
            return tariff(trip, AccommodationType.CABIN_4BED.name()).divide(BigDecimal.valueOf(4), 2, java.math.RoundingMode.CEILING);
        boolean high = CompanyConfig.getInstance().isHighSeason(trip.getDepartureDateTime().toLocalDate());
        return db.tariffs.find(TariffItem.key(trip.getRouteId(), high, category))
                .map(TariffItem::price)
                .orElseThrow(() -> new BusinessException("Δεν υπάρχει τιμή για «" + category + "» στη γραμμή " + trip.getRouteId()));
    }
    public boolean hasTariff(Trip trip, String category) {
        if (AccommodationType.CABIN_4BED_BED.name().equals(category)) return bedSaleOpen(trip) && hasTariff(trip, AccommodationType.CABIN_4BED.name());
        boolean high = CompanyConfig.getInstance().isHighSeason(trip.getDepartureDateTime().toLocalDate());
        return db.tariffs.find(TariffItem.key(trip.getRouteId(), high, category)).isPresent();
    }

    /** Τιμολογεί όλα τα ενεργά εισιτήρια της κράτησης και ενημερώνει το σύνολο. */
    public void price(Booking b, Trip trip) {
        BigDecimal fee = CompanyConfig.getInstance().getServiceFee();
        BigDecimal promo = promoRate(b.getPromoCode(), trip.getDepartureDateTime().toLocalDate());
        LocalDate dep = trip.getDepartureDateTime().toLocalDate();
        for (PassengerTicket p : b.getPassengerTickets()) {
            if (p.isInfantWithoutSeat()) {
                p.setBaseFare(zero()); p.setDiscountAmount(zero()); p.setServiceFee(zero());
                continue;
            }
            p.setServiceFee(fee);
            if (p.getAccommodation().isCabin()) {
                BigDecimal base = p.isWholeCabin() ? tariff(trip, p.getAccommodation().name()) : zero();
                p.setBaseFare(base);
                p.setDiscountAmount(ServiceContext.money(base.multiply(promo)));
                continue;
            }
            BigDecimal base = tariff(trip, p.getAccommodation().name());
            p.setBaseFare(base);
            p.setDiscountAmount(ServiceContext.money(base.multiply(effectiveRate(p, promo, dep))));
        }
        for (VehicleTicket v : b.getVehicleTickets()) {
            BigDecimal base = tariff(trip, v.getCategory().name());
            v.setBaseFare(base);
            v.setDiscountAmount(ServiceContext.money(base.multiply(promo)));
        }
        b.setTotalAmount(total(b));
    }

    public static BigDecimal total(Booking b) {
        BigDecimal t = zero();
        for (Ticket x : b.allTickets()) if (x.isActive()) t = t.add(x.total());
        return ServiceContext.money(t);
    }
    /** Καθαρός ναύλος (χωρίς τέλη) των ενεργών εισιτηρίων – βάση για την προμήθεια πρακτορείου. */
    public static BigDecimal netFares(Booking b) {
        BigDecimal t = zero();
        for (Ticket x : b.allTickets()) if (x.isActive()) t = t.add(x.netFare());
        return ServiceContext.money(t);
    }
    public static BigDecimal serviceFees(Booking b) {
        BigDecimal t = zero();
        for (PassengerTicket x : b.getPassengerTickets()) if (x.isActive()) t = t.add(x.serviceFee());
        return t;
    }

    /** Η συμφερότερη έκπτωση για τον επιβάτη (BR-06). */
    static BigDecimal effectiveRate(PassengerTicket p, BigDecimal promo, LocalDate dep) {
        DiscountType d = p.getDiscountType();
        BigDecimal cat = switch (d) {
            case INFANT_FREE -> new BigDecimal("0.50");    // βρέφος ΜΕ θέση: 50% (χωρίς θέση: δωρεάν, βλ. price)
            case STUDENT_25 -> p.getAccommodation() == AccommodationType.DECK || p.getAccommodation() == AccommodationType.NUMBERED_SEAT
                    ? d.rate() : BigDecimal.ZERO;
            default -> d.rate();
        };
        if (d == DiscountType.PERMANENT_RESIDENT_30 && promo.signum() > 0) {
            // 30% και επιπλέον ο κωδικός πάνω στο υπόλοιπο: 1 − 0,70·(1 − promo)
            return BigDecimal.ONE.subtract(BigDecimal.ONE.subtract(cat).multiply(BigDecimal.ONE.subtract(promo)));
        }
        return cat.max(promo);
    }

    public BigDecimal promoRate(String code, LocalDate d) {
        if (code == null || code.isBlank()) return BigDecimal.ZERO;
        PromoCode pc = db.promoCodes.find(code.trim().toUpperCase()).orElseThrow(() -> new BusinessException("Άγνωστος κωδικός προσφοράς: " + code));
        if (!pc.isValidOn(d)) throw new BusinessException("Ο κωδικός προσφοράς " + code + " δεν ισχύει για την ημερομηνία ταξιδιού");
        return pc.rate();
    }
    private static BigDecimal zero() { return BigDecimal.ZERO.setScale(2); }
}
