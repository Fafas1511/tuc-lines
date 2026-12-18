package gr.tuc.tuclines.model;

/** «entity» Αποθηκευμένο όχημα (FR-AUTH-08). */
public record SavedVehicle(String savedVehicleId, String licensePlate, VehicleCategory category) {
    @Override public String toString() { return licensePlate + " – " + category; }
}
