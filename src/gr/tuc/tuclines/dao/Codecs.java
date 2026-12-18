package gr.tuc.tuclines.dao;

import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.model.state.BookingStates;
import gr.tuc.tuclines.model.state.TripStates;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static gr.tuc.tuclines.dao.Json.*;

/** Codecs JSON για όλες τις οντότητες. Οι καταστάσεις (State) αποθηκεύονται ως όνομα enum. */
public final class Codecs {
    private Codecs() { }

    public static final Codec<Port> PORT = new Codec<>() {
        public String id(Port p) { return p.getPortCode(); }
        public Map<String, Object> toJson(Port p) {
            Map<String, Object> m = obj();
            m.put("portCode", p.getPortCode()); m.put("name", p.getName()); m.put("island", p.getIsland()); m.put("active", p.isActive());
            return m;
        }
        public Port fromJson(Map<String, Object> m) {
            Port p = new Port(str(m, "portCode"), str(m, "name"), str(m, "island"));
            p.setActive(bool(m, "active"));
            return p;
        }
    };

    public static final Codec<Route> ROUTE = new Codec<>() {
        public String id(Route r) { return r.getRouteId(); }
        public Map<String, Object> toJson(Route r) {
            Map<String, Object> m = obj();
            m.put("routeId", r.getRouteId()); m.put("portA", r.getPortA()); m.put("portB", r.getPortB());
            m.put("durationMinutes", r.getDurationMinutes()); m.put("defaultShip", r.getDefaultShip());
            return m;
        }
        public Route fromJson(Map<String, Object> m) {
            return new Route(str(m, "routeId"), str(m, "portA"), str(m, "portB"), integer(m, "durationMinutes", 0), str(m, "defaultShip"));
        }
    };

    public static final Codec<TariffItem> TARIFF = new Codec<>() {
        public String id(TariffItem t) { return t.key(); }
        public Map<String, Object> toJson(TariffItem t) {
            Map<String, Object> m = obj();
            m.put("routeId", t.routeId()); m.put("highSeason", t.highSeason()); m.put("category", t.category()); m.put("price", num(t.price()));
            return m;
        }
        public TariffItem fromJson(Map<String, Object> m) {
            return new TariffItem(str(m, "routeId"), bool(m, "highSeason"), str(m, "category"), dec(m, "price"));
        }
    };

    public static final Codec<Ship> SHIP = new Codec<>() {
        public String id(Ship s) { return s.getShipCode(); }
        public Map<String, Object> toJson(Ship s) {
            Map<String, Object> m = obj();
            m.put("shipCode", s.getShipCode()); m.put("name", s.getName()); m.put("type", s.getTypeDescription());
            m.put("highSpeed", s.isHighSpeed()); m.put("inService", s.isInService());
            m.put("deck", s.getDeckCapacity()); m.put("car", s.getCarCapacity()); m.put("moto", s.getMotoCapacity());
            m.put("camper", s.getCamperCapacity()); m.put("truck", s.getTruckCapacity());
            List<Object> units = new ArrayList<>();
            for (SeatUnit u : s.getUnits()) units.add(unitJson(u));
            m.put("units", units);
            return m;
        }
        public Ship fromJson(Map<String, Object> m) {
            Ship s = new Ship(str(m, "shipCode"), str(m, "name"));
            s.setTypeDescription(str(m, "type")); s.setHighSpeed(bool(m, "highSpeed")); s.setInService(bool(m, "inService"));
            s.setDeckCapacity(integer(m, "deck", 0)); s.setCarCapacity(integer(m, "car", 0)); s.setMotoCapacity(integer(m, "moto", 0));
            s.setCamperCapacity(integer(m, "camper", 0)); s.setTruckCapacity(integer(m, "truck", 0));
            for (Map<String, Object> u : list(m, "units")) s.getUnits().add(unitFrom(u));
            return s;
        }
    };

    static Map<String, Object> unitJson(SeatUnit u) {
        Map<String, Object> m = obj();
        m.put("n", u.number()); m.put("t", u.type().name()); m.put("b", u.beds()); m.put("e", u.nearElevator());
        return m;
    }
    static SeatUnit unitFrom(Map<String, Object> m) {
        return new SeatUnit(str(m, "n"), AccommodationType.valueOf(str(m, "t")), integer(m, "b", 1), bool(m, "e"));
    }

    public static final Codec<ScheduleTemplate> TEMPLATE = new Codec<>() {
        public String id(ScheduleTemplate t) { return t.getTemplateId(); }
        public Map<String, Object> toJson(ScheduleTemplate t) {
            Map<String, Object> m = obj();
            m.put("templateId", t.getTemplateId()); m.put("routeId", t.getRouteId()); m.put("fromPort", t.getFromPort());
            m.put("toPort", t.getToPort()); m.put("shipCode", t.getShipCode()); m.put("departureTime", t.getDepartureTime().toString());
            m.put("daysOfWeek", t.getDaysOfWeek()); m.put("periodStart", t.getPeriodStart().toString()); m.put("periodEnd", t.getPeriodEnd().toString());
            return m;
        }
        public ScheduleTemplate fromJson(Map<String, Object> m) {
            return new ScheduleTemplate(str(m, "templateId"), str(m, "routeId"), str(m, "fromPort"), str(m, "toPort"), str(m, "shipCode"),
                    time(m, "departureTime"), str(m, "daysOfWeek"), date(m, "periodStart"), date(m, "periodEnd"));
        }
    };

    public static final Codec<Trip> TRIP = new Codec<>() {
        public String id(Trip t) { return t.getTripId(); }
        public Map<String, Object> toJson(Trip t) {
            Map<String, Object> m = obj();
            m.put("tripId", t.getTripId()); m.put("templateId", t.getTemplateId()); m.put("routeId", t.getRouteId());
            m.put("fromPort", t.getFromPort()); m.put("toPort", t.getToPort()); m.put("shipCode", t.getShipCode());
            m.put("departure", s(t.getDepartureDateTime())); m.put("arrival", s(t.getArrivalDateTime()));
            m.put("status", t.getStatus().name()); m.put("delayMinutes", t.getDelayMinutes()); m.put("cancelReason", t.getCancelReason());
            m.put("reminderSent", t.isCheckInReminderSent()); m.put("freeCancelNotified", t.isFreeCancellationNotified());
            m.put("deckCapacity", t.getDeckCapacity()); m.put("deckUsed", t.getDeckUsed());
            Map<String, Object> vc = obj(), vu = obj();
            t.getVehicleCapacity().forEach((k, v) -> vc.put(k.name(), v));
            t.getVehicleUsed().forEach((k, v) -> vu.put(k.name(), v));
            m.put("vehicleCapacity", vc); m.put("vehicleUsed", vu);
            // Ο χάρτης θέσεων δεν αποθηκεύεται ανά δρομολόγιο: προέρχεται από το πλοίο (DataStore.attachShipUnits)
            Map<String, Object> occ = obj();
            occ.putAll(t.getOccupiedUnits());
            m.put("occupied", occ);
            return m;
        }
        public Trip fromJson(Map<String, Object> m) {
            Trip t = new Trip();
            t.setTripId(str(m, "tripId")); t.setTemplateId(str(m, "templateId")); t.setRouteId(str(m, "routeId"));
            t.setFromPort(str(m, "fromPort")); t.setToPort(str(m, "toPort")); t.setShipCode(str(m, "shipCode"));
            t.setDepartureDateTime(dt(m, "departure")); t.setArrivalDateTime(dt(m, "arrival"));
            t.changeState(TripStates.of(TripStatus.valueOf(str(m, "status"))));
            t.setDelayMinutes(integer(m, "delayMinutes", 0)); t.setCancelReason(str(m, "cancelReason"));
            t.setCheckInReminderSent(bool(m, "reminderSent")); t.setFreeCancellationNotified(bool(m, "freeCancelNotified"));
            t.setDeckCapacity(integer(m, "deckCapacity", 0)); t.setDeckUsed(integer(m, "deckUsed", 0));
            Map<String, Object> vc = map(m, "vehicleCapacity"), vu = map(m, "vehicleUsed");
            if (vc != null) vc.forEach((k, v) -> t.getVehicleCapacity().put(VehicleCategory.valueOf(k), ((Number) v).intValue()));
            if (vu != null) vu.forEach((k, v) -> t.getVehicleUsed().put(VehicleCategory.valueOf(k), ((Number) v).intValue()));
            Map<String, Object> occ = map(m, "occupied");
            if (occ != null) occ.forEach((k, v) -> t.getOccupiedUnits().put(k, s(v)));
            return t;
        }
    };

    public static final Codec<Agency> AGENCY = new Codec<>() {
        public String id(Agency a) { return a.getAgencyCode(); }
        public Map<String, Object> toJson(Agency a) {
            Map<String, Object> m = obj();
            m.put("agencyCode", a.getAgencyCode()); m.put("name", a.getName()); m.put("vat", a.getVatNumber());
            m.put("email", a.getEmail()); m.put("phone", a.getPhone()); m.put("creditLimit", num(a.getCreditLimit()));
            m.put("debt", num(a.getCurrentBalanceDebt())); m.put("commission", num(a.getCommissionPercentage())); m.put("major", a.isMajorAgency());
            return m;
        }
        public Agency fromJson(Map<String, Object> m) {
            Agency a = new Agency(str(m, "agencyCode"), str(m, "name"));
            a.setVatNumber(str(m, "vat")); a.setEmail(str(m, "email")); a.setPhone(str(m, "phone"));
            a.setCreditLimit(dec(m, "creditLimit")); a.setCurrentBalanceDebt(dec(m, "debt")); a.setCommissionPercentage(dec(m, "commission"));
            a.setMajorAgency(bool(m, "major"));
            return a;
        }
    };

    public static final Codec<PromoCode> PROMO = new Codec<>() {
        public String id(PromoCode p) { return p.code(); }
        public Map<String, Object> toJson(PromoCode p) {
            Map<String, Object> m = obj();
            m.put("code", p.code()); m.put("percent", num(p.discountPercentage()));
            m.put("validFrom", p.validFrom().toString()); m.put("validTo", p.validTo().toString());
            return m;
        }
        public PromoCode fromJson(Map<String, Object> m) {
            return new PromoCode(str(m, "code"), dec(m, "percent"), date(m, "validFrom"), date(m, "validTo"));
        }
    };

    public static final Codec<FinancialTransaction> TX = new Codec<>() {
        public String id(FinancialTransaction t) { return t.transactionId(); }
        public Map<String, Object> toJson(FinancialTransaction t) {
            Map<String, Object> m = obj();
            m.put("id", t.transactionId()); m.put("timestamp", t.timestamp().toString()); m.put("type", t.type().name());
            m.put("method", t.paymentMethod()); m.put("amount", num(t.amount())); m.put("bookingCode", t.bookingCode());
            m.put("agencyCode", t.agencyCode()); m.put("bankRef", t.bankReferenceCode()); m.put("reason", t.reason());
            m.put("reverses", t.reversesTransactionId());
            return m;
        }
        public FinancialTransaction fromJson(Map<String, Object> m) {
            return new FinancialTransaction(str(m, "id"), dt(m, "timestamp"), TransactionType.valueOf(str(m, "type")), str(m, "method"),
                    dec(m, "amount"), str(m, "bookingCode"), str(m, "agencyCode"), str(m, "bankRef"), str(m, "reason"), str(m, "reverses"));
        }
    };

    public static final Codec<NotificationRecord> NOTIFICATION = new Codec<>() {
        public String id(NotificationRecord n) { return n.notificationId(); }
        public Map<String, Object> toJson(NotificationRecord n) {
            Map<String, Object> m = obj();
            m.put("id", n.notificationId()); m.put("sentAt", n.sentAt().toString()); m.put("customerId", n.customerId());
            m.put("agencyCode", n.agencyCode()); m.put("recipient", n.recipientAddress()); m.put("channel", n.channel().name());
            m.put("tripId", n.tripId()); m.put("bookingCode", n.bookingCode()); m.put("body", n.messageBody());
            return m;
        }
        public NotificationRecord fromJson(Map<String, Object> m) {
            return new NotificationRecord(str(m, "id"), dt(m, "sentAt"), str(m, "customerId"), str(m, "agencyCode"), str(m, "recipient"),
                    NotificationChannel.valueOf(str(m, "channel")), str(m, "tripId"), str(m, "bookingCode"), str(m, "body"));
        }
    };

    public static final Codec<WeatherBulletin> BULLETIN = new Codec<>() {
        public String id(WeatherBulletin b) { return b.getBulletinId(); }
        public Map<String, Object> toJson(WeatherBulletin b) {
            Map<String, Object> m = obj();
            m.put("id", b.getBulletinId()); m.put("port", b.getPortCode()); m.put("issuedAt", s(b.getIssuedAt()));
            m.put("kind", b.getKind().name()); m.put("validFrom", s(b.getValidFrom())); m.put("validTo", s(b.getValidTo()));
            m.put("bft", b.getWindBft()); m.put("supersedes", b.getSupersedes()); m.put("provider", b.getProvider());
            m.put("fetchedAt", s(b.getFetchedAt())); m.put("superseded", b.isSuperseded());
            return m;
        }
        public WeatherBulletin fromJson(Map<String, Object> m) {
            WeatherBulletin b = new WeatherBulletin(str(m, "id"), str(m, "port"), dt(m, "issuedAt"), WeatherBulletin.Kind.valueOf(str(m, "kind")),
                    dt(m, "validFrom"), dt(m, "validTo"), integerOrNull(m, "bft"), str(m, "supersedes"), str(m, "provider"), dt(m, "fetchedAt"));
            b.setSuperseded(bool(m, "superseded"));
            return b;
        }
    };

    public static final Codec<SalesEvent> SALES_EVENT = new Codec<>() {
        public String id(SalesEvent e) { return e.getEventId(); }
        public Map<String, Object> toJson(SalesEvent e) {
            Map<String, Object> m = obj();
            m.put("eventId", e.getEventId()); m.put("occurredAt", e.getOccurredAt().toString()); m.put("type", e.getType());
            m.put("sailingId", e.getSailingId()); m.put("channel", e.getChannel()); m.put("posted", e.isPosted());
            Map<String, Object> items = obj();
            items.putAll(e.getItems());
            m.put("items", items);
            return m;
        }
        public SalesEvent fromJson(Map<String, Object> m) {
            SalesEvent e = new SalesEvent(str(m, "eventId"), dt(m, "occurredAt"), str(m, "type"), str(m, "sailingId"), str(m, "channel"));
            e.setPosted(bool(m, "posted"));
            Map<String, Object> items = map(m, "items");
            if (items != null) items.forEach((k, v) -> e.getItems().put(k, ((Number) v).intValue()));
            return e;
        }
    };

    public static final Codec<AgencyRequest> AGENCY_REQUEST = new Codec<>() {
        public String id(AgencyRequest r) { return r.getRequestId(); }
        public Map<String, Object> toJson(AgencyRequest r) {
            Map<String, Object> m = obj();
            m.put("requestId", r.getRequestId()); m.put("agencyCode", r.getAgencyCode()); m.put("type", r.getRequestType());
            m.put("agencyRef", r.getAgencyRef()); m.put("receivedAt", s(r.getReceivedAt())); m.put("processedAt", s(r.getProcessedAt()));
            m.put("approved", r.getApproved()); m.put("reason", r.getRejectionReason()); m.put("bookingCode", r.getBookingCode());
            m.put("result", r.getResultJson()); m.put("posted", r.isResultPosted()); m.put("payload", r.getPayload());
            return m;
        }
        public AgencyRequest fromJson(Map<String, Object> m) {
            AgencyRequest r = new AgencyRequest(str(m, "requestId"), str(m, "agencyCode"), str(m, "type"), str(m, "agencyRef"),
                    dt(m, "receivedAt"), map(m, "payload"));
            r.setProcessedAt(dt(m, "processedAt"));
            Object a = m.get("approved");
            r.setApproved(a == null ? null : (Boolean) a);
            r.setRejectionReason(str(m, "reason")); r.setBookingCode(str(m, "bookingCode"));
            r.setResultJson(str(m, "result")); r.setResultPosted(bool(m, "posted"));
            return r;
        }
    };

    public static final Codec<StaffUser> STAFF = new Codec<>() {
        public String id(StaffUser u) { return u.email(); }
        public Map<String, Object> toJson(StaffUser u) {
            Map<String, Object> m = obj();
            m.put("email", u.email()); m.put("fullName", u.fullName()); m.put("role", u.role().name()); m.put("passwordHash", u.passwordHash());
            return m;
        }
        public StaffUser fromJson(Map<String, Object> m) {
            return new StaffUser(str(m, "email"), str(m, "fullName"), Role.valueOf(str(m, "role")), str(m, "passwordHash"));
        }
    };

    public static final Codec<Customer> CUSTOMER = new Codec<>() {
        public String id(Customer c) { return c.getCustomerId(); }
        public Map<String, Object> toJson(Customer c) {
            Map<String, Object> m = obj();
            m.put("customerId", c.getCustomerId()); m.put("fullName", c.getFullName()); m.put("email", c.getEmail());
            m.put("mobile", c.getMobilePhone()); m.put("passwordHash", c.getPasswordHash()); m.put("residentIsland", c.getResidentIsland());
            m.put("birthDate", s(c.getBirthDate())); m.put("blockedUntil", s(c.getBlockedUntilDate()));
            m.put("preferredChannel", c.getPreferredChannel().name());
            m.put("wallet", num(c.getWalletBalance()));
            m.put("expiredHolds", c.getExpiredBookingTimes().stream().map(Object::toString).toList());
            List<Object> sp = new ArrayList<>();
            for (SavedPassenger p : c.getSavedPassengers()) {
                Map<String, Object> x = obj();
                x.put("id", p.savedPassengerId()); x.put("fullName", p.fullName()); x.put("birthDate", s(p.birthDate()));
                x.put("idNumber", p.idOrPassportNumber()); x.put("gender", p.gender());
                x.put("discount", p.defaultDiscount().name()); x.put("doc", p.discountDocNumber());
                sp.add(x);
            }
            m.put("savedPassengers", sp);
            List<Object> sv = new ArrayList<>();
            for (SavedVehicle v : c.getSavedVehicles()) {
                Map<String, Object> x = obj();
                x.put("id", v.savedVehicleId()); x.put("plate", v.licensePlate()); x.put("category", v.category().name());
                sv.add(x);
            }
            m.put("savedVehicles", sv);
            List<Object> pm = new ArrayList<>();
            for (SavedPaymentMethod p : c.getSavedPaymentMethods()) {
                Map<String, Object> x = obj();
                x.put("id", p.methodId()); x.put("method", p.method()); x.put("holder", p.holderName()); x.put("last4", p.last4Digits());
                x.put("token", p.paymentGatewayToken()); x.put("expiry", p.expiryMonthYear()); x.put("irisMobile", p.irisMobile());
                pm.add(x);
            }
            m.put("paymentMethods", pm);
            BillingProfile b = c.getBillingProfile();
            if (b != null) {
                Map<String, Object> x = obj();
                x.put("companyName", b.companyName()); x.put("vat", b.vatNumber()); x.put("taxOffice", b.taxOffice()); x.put("address", b.address());
                m.put("billing", x);
            }
            return m;
        }
        public Customer fromJson(Map<String, Object> m) {
            Customer c = new Customer(str(m, "customerId"), str(m, "fullName"), str(m, "email"));
            c.setMobilePhone(str(m, "mobile")); c.setPasswordHash(str(m, "passwordHash")); c.setResidentIsland(str(m, "residentIsland"));
            c.setBirthDate(date(m, "birthDate")); c.setBlockedUntilDate(date(m, "blockedUntil"));
            c.setPreferredChannel(NotificationChannel.valueOf(str(m, "preferredChannel")));
            if (m.get("wallet") != null) c.setWalletBalance(dec(m, "wallet"));
            Object eh = m.get("expiredHolds");
            if (eh instanceof List<?> l) for (Object o : l) c.getExpiredBookingTimes().add(java.time.LocalDateTime.parse(o.toString()));
            for (Map<String, Object> x : list(m, "savedPassengers"))
                c.getSavedPassengers().add(new SavedPassenger(str(x, "id"), str(x, "fullName"), date(x, "birthDate"), str(x, "idNumber"),
                        str(x, "gender"), DiscountType.valueOf(str(x, "discount")), str(x, "doc")));
            for (Map<String, Object> x : list(m, "savedVehicles"))
                c.getSavedVehicles().add(new SavedVehicle(str(x, "id"), str(x, "plate"), VehicleCategory.valueOf(str(x, "category"))));
            for (Map<String, Object> x : list(m, "paymentMethods"))
                c.getSavedPaymentMethods().add(new SavedPaymentMethod(str(x, "id"), str(x, "method"), str(x, "holder"), str(x, "last4"),
                        str(x, "token"), str(x, "expiry"), str(x, "irisMobile")));
            Map<String, Object> b = map(m, "billing");
            if (b != null) c.setBillingProfile(new BillingProfile(str(b, "companyName"), str(b, "vat"), str(b, "taxOffice"), str(b, "address")));
            return c;
        }
    };

    public static final Codec<Booking> BOOKING = new Codec<>() {
        public String id(Booking b) { return b.getBookingCode(); }
        public Map<String, Object> toJson(Booking b) {
            Map<String, Object> m = obj();
            m.put("bookingCode", b.getBookingCode()); m.put("tripId", b.getTripId()); m.put("customerId", b.getCustomerId());
            m.put("agencyCode", b.getAgencyCode()); m.put("agencyRef", b.getAgencyRef()); m.put("promoCode", b.getPromoCode());
            m.put("invoiceOrReceipt", b.getInvoiceOrReceipt()); m.put("paymentMethod", b.getPaymentMethod());
            m.put("paymentReference", b.getPaymentReference()); m.put("paymentProvider", b.getPaymentProvider());
            m.put("paymentAttempt", b.getPaymentAttempt()); m.put("pendingPaymentId", b.getPendingPaymentId());
            m.put("pendingPaymentSince", s(b.getPendingPaymentSince())); m.put("pendingRefund", num(b.getPendingRefundAmount()));
            m.put("pendingRefundReason", b.getPendingRefundReason()); m.put("refundSeq", b.getRefundSeq()); m.put("refundError", b.getRefundError()); m.put("billingName", b.getBillingName());
            m.put("billingAddress", b.getBillingAddress()); m.put("billingVat", b.getBillingVat());
            m.put("billingCompany", b.getBillingCompany()); m.put("billingTaxOffice", b.getBillingTaxOffice());
            m.put("createdAt", s(b.getCreatedAt())); m.put("expiresAt", s(b.getExpiresAt())); m.put("confirmedAt", s(b.getConfirmedAt()));
            m.put("status", b.getStatus().name()); m.put("salesChannel", b.getSalesChannel().name());
            m.put("totalAmount", num(b.getTotalAmount())); m.put("refundedAmount", num(b.getRefundedAmount()));
            List<Object> pts = new ArrayList<>();
            for (PassengerTicket t : b.getPassengerTickets()) {
                Map<String, Object> x = ticketBase(t);
                x.put("fullName", t.getFullName()); x.put("birthDate", s(t.getBirthDate())); x.put("idNumber", t.getIdOrPassportNumber());
                x.put("gender", t.getGender()); x.put("nationality", t.getNationality());
                x.put("accommodation", t.getAccommodation() == null ? null : t.getAccommodation().name());
                x.put("unit", t.getSeatOrCabinNumber()); x.put("wholeCabin", t.isWholeCabin()); x.put("infantNoSeat", t.isInfantWithoutSeat());
                x.put("wheelchair", t.isRequiresWheelchair()); x.put("discount", t.getDiscountType().name()); x.put("doc", t.getDiscountDocNumber());
                x.put("serviceFee", num(t.serviceFee())); x.put("accIndex", t.getAccommodationIndex()); x.put("cabinNo", t.getCabinNo());
                pts.add(x);
            }
            m.put("passengers", pts);
            List<Object> vts = new ArrayList<>();
            for (VehicleTicket t : b.getVehicleTickets()) {
                Map<String, Object> x = ticketBase(t);
                x.put("plate", t.getLicensePlate()); x.put("category", t.getCategory().name()); x.put("driverIndex", t.getDriverIndex());
                vts.add(x);
            }
            m.put("vehicles", vts);
            return m;
        }
        private Map<String, Object> ticketBase(Ticket t) {
            Map<String, Object> x = obj();
            x.put("ticketNumber", t.getTicketNumber()); x.put("index", t.getIndex()); x.put("baseFare", num(t.getBaseFare()));
            x.put("discountAmount", num(t.getDiscountAmount())); x.put("checkedIn", t.isCheckedIn()); x.put("active", t.isActive()); x.put("ext", t.getExternalIndex());
            return x;
        }
        private void readBase(Ticket t, Map<String, Object> x) {
            t.setTicketNumber(str(x, "ticketNumber")); t.setBaseFare(dec(x, "baseFare")); t.setDiscountAmount(dec(x, "discountAmount"));
            t.setCheckedIn(bool(x, "checkedIn")); t.setActive(bool(x, "active")); t.setExternalIndex(integerOrNull(x, "ext"));
        }
        public Booking fromJson(Map<String, Object> m) {
            Booking b = new Booking(str(m, "bookingCode"));
            b.setTripId(str(m, "tripId")); b.setCustomerId(str(m, "customerId")); b.setAgencyCode(str(m, "agencyCode"));
            b.setAgencyRef(str(m, "agencyRef")); b.setPromoCode(str(m, "promoCode")); b.setInvoiceOrReceipt(str(m, "invoiceOrReceipt"));
            b.setPaymentMethod(str(m, "paymentMethod")); b.setPaymentReference(str(m, "paymentReference"));
            b.setPaymentProvider(str(m, "paymentProvider")); b.setPaymentAttempt(integer(m, "paymentAttempt", 1));
            b.setPendingPaymentId(str(m, "pendingPaymentId")); b.setPendingPaymentSince(dt(m, "pendingPaymentSince"));
            if (m.get("pendingRefund") != null) b.setPendingRefundAmount(dec(m, "pendingRefund"));
            b.setPendingRefundReason(str(m, "pendingRefundReason")); b.setRefundSeq(integer(m, "refundSeq", 0)); b.setRefundError(str(m, "refundError"));
            b.setBillingName(str(m, "billingName")); b.setBillingAddress(str(m, "billingAddress")); b.setBillingVat(str(m, "billingVat"));
            b.setBillingCompany(str(m, "billingCompany")); b.setBillingTaxOffice(str(m, "billingTaxOffice"));
            b.setCreatedAt(dt(m, "createdAt")); b.setExpiresAt(dt(m, "expiresAt")); b.setConfirmedAt(dt(m, "confirmedAt"));
            b.changeState(BookingStates.of(BookingStatus.valueOf(str(m, "status"))));
            b.setSalesChannel(SalesChannel.valueOf(str(m, "salesChannel")));
            b.setTotalAmount(dec(m, "totalAmount")); b.setRefundedAmount(dec(m, "refundedAmount"));
            for (Map<String, Object> x : list(m, "passengers")) {
                PassengerTicket t = new PassengerTicket(b.getBookingCode(), integer(x, "index", 0));
                readBase(t, x);
                t.setFullName(str(x, "fullName")); t.setBirthDate(date(x, "birthDate")); t.setIdOrPassportNumber(str(x, "idNumber"));
                t.setGender(str(x, "gender")); t.setNationality(str(x, "nationality"));
                String acc = str(x, "accommodation");
                t.setAccommodation(acc == null ? null : AccommodationType.valueOf(acc));
                t.setSeatOrCabinNumber(str(x, "unit")); t.setWholeCabin(bool(x, "wholeCabin")); t.setInfantWithoutSeat(bool(x, "infantNoSeat"));
                t.setRequiresWheelchair(bool(x, "wheelchair")); t.setDiscountType(DiscountType.valueOf(str(x, "discount")));
                t.setDiscountDocNumber(str(x, "doc")); t.setServiceFee(dec(x, "serviceFee"));
                t.setAccommodationIndex(integerOrNull(x, "accIndex")); t.setCabinNo(integerOrNull(x, "cabinNo"));
                b.getPassengerTickets().add(t);
            }
            for (Map<String, Object> x : list(m, "vehicles")) {
                VehicleTicket t = new VehicleTicket(b.getBookingCode(), integer(x, "index", 0));
                readBase(t, x);
                t.setLicensePlate(str(x, "plate")); t.setCategory(VehicleCategory.valueOf(str(x, "category")));
                t.setDriverIndex(integerOrNull(x, "driverIndex"));
                b.getVehicleTickets().add(t);
            }
            return b;
        }
    };
}
