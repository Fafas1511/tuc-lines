package gr.tuc.tuclines.service;

import gr.tuc.tuclines.model.VehicleCategory;

/** Στοιχεία οχήματος· driverIndex = θέση του οδηγού στη λίστα επιβατών της ίδιας κράτησης. */
public record VehicleData(VehicleCategory category, String licensePlate, int driverIndex) { }
