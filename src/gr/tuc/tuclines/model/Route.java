package gr.tuc.tuclines.model;

/** «entity» Γραμμή: απευθείας σύνδεση δύο λιμανιών (GRAMMES.DAT). Ο τιμοκατάλογος είναι ίδιος και για τις 2 κατευθύνσεις (BR-04). */
public class Route {
    private String routeId, portA, portB, defaultShip;
    private int durationMinutes;

    public Route(String routeId, String portA, String portB, int durationMinutes, String defaultShip) {
        this.routeId = routeId; this.portA = portA; this.portB = portB; this.durationMinutes = durationMinutes; this.defaultShip = defaultShip;
    }
    public String getRouteId() { return routeId; }
    public String getPortA() { return portA; }
    public String getPortB() { return portB; }
    public int getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(int d) { durationMinutes = d; }
    public String getDefaultShip() { return defaultShip; }
    public boolean connects(String a, String b) { return (portA.equals(a) && portB.equals(b)) || (portA.equals(b) && portB.equals(a)); }
    @Override public String toString() { return routeId; }
}
