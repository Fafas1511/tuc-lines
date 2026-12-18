package gr.tuc.tuclines.model;

/** «entity» Στοιχεία τιμολόγησης (FR-AUTH-10). */
public record BillingProfile(String companyName, String vatNumber, String taxOffice, String address) { }
