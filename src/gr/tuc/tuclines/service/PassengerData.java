package gr.tuc.tuclines.service;

import gr.tuc.tuclines.model.AccommodationType;
import gr.tuc.tuclines.model.DiscountType;

import java.time.LocalDate;

/** Στοιχεία επιβάτη από τη φόρμα κράτησης ή από αίτημα ISSUE πρακτορείου. */
public record PassengerData(String fullName, LocalDate birthDate, String idOrPassport, String gender, String nationality,
                            AccommodationType accommodation, DiscountType discount, String discountDoc,
                            boolean wheelchair, boolean infantWithoutSeat) { }
