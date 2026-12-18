package gr.tuc.tuclines.model;

/** Τύπος οικονομικής κίνησης. Διορθώσεις γίνονται μόνο με REVERSAL (BR-12). */
public enum TransactionType {
    PAYMENT, REFUND, AGENCY_CHARGE, AGENCY_CREDIT, AGENCY_DEPOSIT, REVERSAL,
    /** Κινήσεις του πορτοφολιού πελάτη (FR-CANC-07): πίστωση από επιστροφή, χρέωση από πληρωμή κράτησης. */
    WALLET_CREDIT, WALLET_DEBIT
}
