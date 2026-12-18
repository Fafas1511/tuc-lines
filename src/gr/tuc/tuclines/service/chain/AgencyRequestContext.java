package gr.tuc.tuclines.service.chain;

import gr.tuc.tuclines.model.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Κοινό αντικείμενο που περνά από όλους τους κρίκους της αλυσίδας για ένα αίτημα. */
public class AgencyRequestContext {
    public final AgencyRequest request;
    public final Map<String, Object> payload;
    public final LocalDateTime now;
    public Agency agency;
    public Trip trip;
    public Booking booking;
    // RESERVE
    public record Line(AccommodationType type, int quantity, int occupantsPerCabin) { }
    public final List<Line> lines = new ArrayList<>();
    public final Map<VehicleCategory, Integer> vehicles = new EnumMap<>(VehicleCategory.class);
    public int infantsWithoutSeat;
    public LocalDateTime holdUntil;
    // ISSUE / CANCEL
    public BigDecimal charge;
    public final List<Ticket> ticketsToCancel = new ArrayList<>();
    // SETTLEMENT
    public BigDecimal settlementAmount;
    public String paymentReference;

    public AgencyRequestContext(AgencyRequest request, LocalDateTime now) {
        this.request = request;
        this.payload = request.getPayload();
        this.now = now;
    }
}
