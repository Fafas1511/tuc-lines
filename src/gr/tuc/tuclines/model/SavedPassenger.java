package gr.tuc.tuclines.model;

import java.time.LocalDate;

/** «entity» Αποθηκευμένος συνταξιδιώτης στο προφίλ (FR-AUTH-07, FR-AUTH-09). */
public record SavedPassenger(String savedPassengerId, String fullName, LocalDate birthDate, String idOrPassportNumber,
                             String gender, DiscountType defaultDiscount, String discountDocNumber) {
    @Override public String toString() { return fullName + " (" + birthDate + ")"; }
}
