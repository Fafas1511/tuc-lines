package gr.tuc.tuclines.model;

/** Καταστάσεις κράτησης (Σχήμα 9 – State Machine Booking). */
public enum BookingStatus { PENDING_PAYMENT, CONFIRMED, CHECKED_IN, COMPLETED, CANCELLED, EXPIRED, NO_SHOW }
