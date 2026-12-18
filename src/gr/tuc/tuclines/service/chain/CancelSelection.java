package gr.tuc.tuclines.service.chain;

import gr.tuc.tuclines.model.PassengerTicket;
import gr.tuc.tuclines.model.Ticket;
import gr.tuc.tuclines.model.VehicleTicket;

import java.util.List;

/** CANCEL: τα passengerIndexes/vehicleIndexes αντιστοιχούν σε ενεργά εισιτήρια (χωρίς αυτά: ολόκληρη η κράτηση). */
public class CancelSelection extends AgencyRequestHandler {
    @Override protected String check(AgencyRequestContext c) {
        Object pi = c.payload.get("passengerIndexes"), vi = c.payload.get("vehicleIndexes");
        if (pi == null && vi == null) {
            c.ticketsToCancel.addAll(c.booking.allTickets().stream().filter(Ticket::isActive).toList());
            return null;
        }
        if (pi instanceof List<?> l) for (Object o : l) {
            int idx = ((Number) o).intValue();
            PassengerTicket t = c.booking.getPassengerTickets().stream()
                    .filter(x -> x.isActive() && (x.getExternalIndex() != null ? x.getExternalIndex() == idx : x.getIndex() == idx)).findFirst().orElse(null);
            if (t == null) return "Άγνωστος ή ήδη ακυρωμένος επιβάτης με index " + idx;
            c.ticketsToCancel.add(t);
        }
        if (vi instanceof List<?> l) for (Object o : l) {
            int idx = ((Number) o).intValue();
            VehicleTicket t = c.booking.getVehicleTickets().stream()
                    .filter(x -> x.isActive() && (x.getExternalIndex() != null ? x.getExternalIndex() == idx : x.getIndex() == idx)).findFirst().orElse(null);
            if (t == null) return "Άγνωστο ή ήδη ακυρωμένο όχημα με index " + idx;
            c.ticketsToCancel.add(t);
        }
        return c.ticketsToCancel.isEmpty() ? "Δεν επιλέχθηκαν εισιτήρια για ακύρωση" : null;
    }
}
