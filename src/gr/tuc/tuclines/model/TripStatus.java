package gr.tuc.tuclines.model;

/** Καταστάσεις δρομολογίου (Σχήμα 10 – State Machine Trip). */
public enum TripStatus { SCHEDULED, CHECK_IN_OPEN, CHECK_IN_CLOSED, DELAYED, DEPARTED, COMPLETED, CANCELLED }
