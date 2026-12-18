package gr.tuc.tuclines.integration;

/** Μηνύματα προς τον πελάτη ανάλογα με τον λόγο απόρριψης (κοινά για τους δύο παρόχους). */
public final class PaymentMessages {
    private PaymentMessages() { }
    public static String reason(String code, String fallback) {
        if (code == null) return fallback == null ? "Η πληρωμή απορρίφθηκε" : fallback;
        return switch (code) {
            case "insufficient_funds", "ANEPARKES_YPOLOIPO" -> "Ανεπαρκές υπόλοιπο";
            case "expired_card", "LIGMENI_KARTA" -> "Η κάρτα έχει λήξει";
            case "card_declined", "ARNISI_TRAPEZAS" -> "Η τράπεζα αρνήθηκε τη συναλλαγή";
            case "ARNISI_PELATI" -> "Απορρίψατε την πληρωμή στην εφαρμογή της τράπεζάς σας";
            case "LIXI_PROTHESMIAS" -> "Η πληρωμή IRIS δεν εγκρίθηκε εγκαίρως στην εφαρμογή της τράπεζας";
            case "invalid_number", "E04" -> "Μη έγκυρα στοιχεία κάρτας ή κινητού";
            case "invalid_expiry" -> "Μη έγκυρη ημερομηνία λήξης";
            case "invalid_cvc" -> "Μη έγκυρο CVC";
            case "amount_too_large", "E06" -> "Το ποσό επιστροφής υπερβαίνει το υπόλοιπο";
            case "charge_not_refundable", "E07" -> "Η συναλλαγή δεν επιτρέπει αυτή την ενέργεια";
            default -> fallback == null ? "Η πληρωμή απορρίφθηκε (" + code + ")" : fallback;
        };
    }
}
