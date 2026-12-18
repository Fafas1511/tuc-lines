package gr.tuc.tuclines.model;

/** «entity» Εισιτήριο οχήματος· ο οδηγός είναι υποχρεωτικά ενήλικος επιβάτης της ίδιας κράτησης (BR-02). */
public class VehicleTicket extends Ticket {
    private String licensePlate;
    private VehicleCategory category;
    /** Δείκτης (index) του PassengerTicket-οδηγού. */
    private Integer driverIndex;

    public VehicleTicket(String bookingCode, int index) { super(bookingCode, index); }
    public String getLicensePlate() { return licensePlate; }
    public void setLicensePlate(String p) { licensePlate = p; }
    public VehicleCategory getCategory() { return category; }
    public void setCategory(VehicleCategory c) { category = c; }
    public Integer getDriverIndex() { return driverIndex; }
    public void setDriverIndex(Integer d) { driverIndex = d; }
    @Override public String describe() { return category.label + " " + (licensePlate == null ? "(χωρίς πινακίδα)" : licensePlate); }
}
