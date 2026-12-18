package gr.tuc.tuclines.model;

import java.util.ArrayList;
import java.util.List;

/** «entity» Πλοίο με χωρητικότητες ανά κατηγορία (PLOIA.DAT) και τις θέσεις/καμπίνες του (THESEIS.DAT). */
public class Ship {
    private final String shipCode;
    private String name, typeDescription;
    private boolean highSpeed, inService = true;
    private int deckCapacity, carCapacity, motoCapacity, camperCapacity, truckCapacity;
    private final List<SeatUnit> units = new ArrayList<>();

    public Ship(String shipCode, String name) { this.shipCode = shipCode; this.name = name; }

    public String getShipCode() { return shipCode; }
    public String getName() { return name; }
    public void setName(String n) { name = n; }
    public String getTypeDescription() { return typeDescription; }
    public void setTypeDescription(String t) { typeDescription = t; }
    public boolean isHighSpeed() { return highSpeed; }
    public void setHighSpeed(boolean h) { highSpeed = h; }
    public boolean isInService() { return inService; }
    public void setInService(boolean s) { inService = s; }
    public int getDeckCapacity() { return deckCapacity; }
    public void setDeckCapacity(int c) { deckCapacity = c; }
    public int getCarCapacity() { return carCapacity; }
    public void setCarCapacity(int c) { carCapacity = c; }
    public int getMotoCapacity() { return motoCapacity; }
    public void setMotoCapacity(int c) { motoCapacity = c; }
    public int getCamperCapacity() { return camperCapacity; }
    public void setCamperCapacity(int c) { camperCapacity = c; }
    public int getTruckCapacity() { return truckCapacity; }
    public void setTruckCapacity(int c) { truckCapacity = c; }
    public List<SeatUnit> getUnits() { return units; }

    public int vehicleCapacity(VehicleCategory c) {
        return switch (c) { case CAR -> carCapacity; case MOTORCYCLE -> motoCapacity; case CAMPER -> camperCapacity; case TRUCK -> truckCapacity; };
    }
    public long unitCount(AccommodationType t) { return units.stream().filter(u -> u.type() == t).count(); }
    @Override public String toString() { return name + " (" + shipCode + ")"; }
}
