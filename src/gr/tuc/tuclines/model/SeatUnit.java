package gr.tuc.tuclines.model;

/**
 * «entity» Μονάδα θέσης πλοίου: αριθμημένη θέση ή καμπίνα (THESEIS.DAT).
 * Αντιστοιχεί στην οντότητα Cabin του domain model, επεκτεταμένη ώστε να καλύπτει και τις αριθμημένες θέσεις.
 */
public record SeatUnit(String number, AccommodationType type, int beds, boolean nearElevator) { }
