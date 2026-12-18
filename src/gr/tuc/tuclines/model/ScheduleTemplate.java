package gr.tuc.tuclines.model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;

/** «entity» Πρότυπο δρομολογίου (PROGRAMMA.DAT): γραμμή, κατεύθυνση, πλοίο, ώρα, ημέρες, περίοδος. */
public class ScheduleTemplate {
    private final String templateId;
    private String routeId, fromPort, toPort, shipCode;
    private LocalTime departureTime;
    /** Μάσκα ημερών Δευτέρα→Κυριακή, π.χ. 1010101. */
    private String daysOfWeek;
    private LocalDate periodStart, periodEnd;

    public ScheduleTemplate(String templateId, String routeId, String fromPort, String toPort, String shipCode,
                            LocalTime departureTime, String daysOfWeek, LocalDate periodStart, LocalDate periodEnd) {
        this.templateId = templateId; this.routeId = routeId; this.fromPort = fromPort; this.toPort = toPort; this.shipCode = shipCode;
        this.departureTime = departureTime; this.daysOfWeek = daysOfWeek; this.periodStart = periodStart; this.periodEnd = periodEnd;
    }
    public boolean runsOn(LocalDate d) {
        if (d.isBefore(periodStart) || d.isAfter(periodEnd)) return false;
        int idx = d.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue();
        return daysOfWeek.length() == 7 && daysOfWeek.charAt(idx) == '1';
    }
    public String getTemplateId() { return templateId; }
    public String getRouteId() { return routeId; }
    public void setRouteId(String r) { routeId = r; }
    public String getFromPort() { return fromPort; }
    public void setFromPort(String p) { fromPort = p; }
    public String getToPort() { return toPort; }
    public void setToPort(String p) { toPort = p; }
    public String getShipCode() { return shipCode; }
    public void setShipCode(String s) { shipCode = s; }
    public LocalTime getDepartureTime() { return departureTime; }
    public void setDepartureTime(LocalTime t) { departureTime = t; }
    public String getDaysOfWeek() { return daysOfWeek; }
    public void setDaysOfWeek(String d) { daysOfWeek = d; }
    public LocalDate getPeriodStart() { return periodStart; }
    public void setPeriodStart(LocalDate d) { periodStart = d; }
    public LocalDate getPeriodEnd() { return periodEnd; }
    public void setPeriodEnd(LocalDate d) { periodEnd = d; }
    @Override public String toString() { return templateId + " " + fromPort + "→" + toPort + " " + departureTime; }
}
