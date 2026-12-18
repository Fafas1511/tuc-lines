package gr.tuc.tuclines.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** «entity» Κωδικός προσφοράς (FR-PRIC-06, FR-PRIC-09). */
public record PromoCode(String code, BigDecimal discountPercentage, LocalDate validFrom, LocalDate validTo) {
    public boolean isValidOn(LocalDate d) { return !d.isBefore(validFrom) && !d.isAfter(validTo); }
    public BigDecimal rate() { return discountPercentage.movePointLeft(2); }
}
