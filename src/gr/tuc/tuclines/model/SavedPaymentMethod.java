package gr.tuc.tuclines.model;

/**
 * «entity» Αποθηκευμένο μέσο πληρωμής (SavedCard του domain model, επεκτεταμένο και για IRIS).
 * Για κάρτες αποθηκεύονται μόνο τα 4 τελευταία ψηφία και το token του παρόχου – ποτέ PAN/CVV (ΜΛΑ-05).
 */
public record SavedPaymentMethod(String methodId, String method, String holderName, String last4Digits,
                                 String paymentGatewayToken, String expiryMonthYear, String irisMobile) {
    @Override public String toString() {
        return "CARD".equals(method) ? "Κάρτα •••• " + last4Digits + " (" + expiryMonthYear + ")" : "IRIS – κινητό " + irisMobile;
    }
}
