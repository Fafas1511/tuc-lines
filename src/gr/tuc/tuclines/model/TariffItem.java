package gr.tuc.tuclines.model;

import java.math.BigDecimal;

/**
 * «entity» Γραμμή τιμοκαταλόγου (με ΦΠΑ). category = όνομα AccommodationType ή VehicleCategory.
 * Αμετάβλητο: μια αλλαγή τιμής δημιουργεί νέο αντικείμενο, οπότε οι πληρωμένες κρατήσεις κρατούν
 * την τιμή που αποθηκεύτηκε στα εισιτήριά τους (BR-04).
 */
public record TariffItem(String routeId, boolean highSeason, String category, BigDecimal price) {
    public String key() { return key(routeId, highSeason, category); }
    public static String key(String routeId, boolean high, String category) { return routeId + "|" + (high ? "H" : "L") + "|" + category; }
}
