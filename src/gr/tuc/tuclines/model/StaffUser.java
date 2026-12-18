package gr.tuc.tuclines.model;

/** Λογαριασμός προσωπικού (Υπάλληλος Λιμένα, Διαχειριστής). */
public record StaffUser(String email, String fullName, Role role, String passwordHash) { }
