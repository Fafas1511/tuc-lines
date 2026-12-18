package gr.tuc.tuclines.service;

import gr.tuc.tuclines.model.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Αναφορές (UC-18, FR-SV-03..07). Κάθε αναφορά είναι πίνακας (κεφαλίδα + γραμμές) που εμφανίζεται και εξάγεται σε CSV. */
public class ReportService {
    public record Table(String title, List<String> header, List<List<String>> rows) {
        public String toCsv() {
            StringBuilder sb = new StringBuilder("﻿");    // BOM ώστε το Excel να διαβάζει σωστά τα ελληνικά
            sb.append(String.join(";", header)).append("\r\n");
            for (List<String> r : rows) {
                List<String> esc = new ArrayList<>();
                for (String c : r) esc.add(c == null ? "" : c.contains(";") || c.contains("\"") || c.contains("\n") ? "\"" + c.replace("\"", "\"\"") + "\"" : c);
                sb.append(String.join(";", esc)).append("\r\n");
            }
            return sb.toString();
        }
    }
    private final ServiceContext ctx;
    public ReportService(ServiceContext ctx) { this.ctx = ctx; }

    private static String n(BigDecimal b) { return b == null ? "" : b.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString().replace('.', ','); }

    /** FR-SV-03: ημερήσιες πωλήσεις (ποσό, πλήθος εισιτηρίων) ανά δρομολόγιο και κανάλι. */
    public Table dailySales(LocalDate from, LocalDate to) {
        return ctx.db.read(() -> {
            Map<String, long[]> count = new TreeMap<>();
            Map<String, BigDecimal> sum = new TreeMap<>();
            for (Booking b : ctx.db.bookings.findAll()) {
                if (b.getConfirmedAt() == null) continue;
                LocalDate d = b.getConfirmedAt().toLocalDate();
                if (d.isBefore(from) || d.isAfter(to)) continue;
                String key = d + "|" + b.getTripId() + "|" + b.getSalesChannel();
                long tickets = b.allTickets().stream().filter(x -> x.getTicketNumber() != null).count();
                count.computeIfAbsent(key, k -> new long[1])[0] += tickets;
                sum.merge(key, b.getTotalAmount(), BigDecimal::add);
            }
            List<List<String>> rows = new ArrayList<>();
            for (String k : count.keySet()) {
                String[] p = k.split("\\|");
                rows.add(List.of(p[0], p[1], p[2], String.valueOf(count.get(k)[0]), n(sum.get(k))));
            }
            return new Table("Ημερήσιες πωλήσεις", List.of("Ημερομηνία", "Δρομολόγιο", "Κανάλι", "Εισιτήρια", "Ποσό (€)"), rows);
        });
    }

    /** FR-SV-04: πληρότητα πλοίων ανά δρομολόγιο. */
    public Table occupancy(LocalDate from, LocalDate to) {
        return ctx.db.read(() -> {
            List<List<String>> rows = new ArrayList<>();
            for (Trip t : ctx.db.trips.findAll().stream().filter(t -> !t.getDepartureDateTime().toLocalDate().isBefore(from)
                    && !t.getDepartureDateTime().toLocalDate().isAfter(to)).sorted(Comparator.comparing(Trip::getDepartureDateTime)).toList()) {
                List<String> r = new ArrayList<>(List.of(t.getTripId(), t.getFromPort() + "→" + t.getToPort(), t.getDepartureDateTime().toString().replace('T', ' '),
                        t.getShipCode(), t.getStatus().name()));
                int cap = 0, used = 0;
                for (AccommodationType a : AccommodationType.values()) {
                    if (a.isSharedBed()) continue;   // περιλαμβάνεται ήδη στις 4κλινες
                    int c = t.capacity(a), u = c - t.available(a);
                    r.add(u + "/" + c);
                    cap += a.isCabin() ? c * a.beds : c; used += a.isCabin() ? u * a.beds : u;
                }
                for (VehicleCategory v : List.of(VehicleCategory.CAR, VehicleCategory.MOTORCYCLE, VehicleCategory.TRUCK)) r.add(t.used(v) + "/" + t.capacity(v));
                r.add(cap == 0 ? "" : String.format(Locale.ROOT, "%.1f%%", 100.0 * used / cap));
                rows.add(r);
            }
            return new Table("Πληρότητα", List.of("Δρομολόγιο", "Γραμμή", "Αναχώρηση", "Πλοίο", "Κατάσταση", "Κατάστρωμα", "Θέσεις", "Καμπ.2", "Καμπ.4",
                    "ΙΧ", "Μοτο", "Φορτηγά", "Πληρότητα κλινών/θέσεων"), rows);
        });
    }

    /** FR-SV-05: καθολικό πληρωμών/επιστροφών. */
    public Table ledger(LocalDate from, LocalDate to) {
        return ctx.db.read(() -> {
            List<List<String>> rows = new ArrayList<>();
            for (FinancialTransaction t : ctx.db.ledger.findAll()) {
                LocalDate d = t.timestamp().toLocalDate();
                if (d.isBefore(from) || d.isAfter(to)) continue;
                rows.add(List.of(t.transactionId(), t.timestamp().toString().replace('T', ' '), t.type().name(), nz(t.paymentMethod()), n(t.amount()),
                        nz(t.bookingCode()), nz(t.agencyCode()), nz(t.bankReferenceCode()), nz(t.reason()), nz(t.reversesTransactionId())));
            }
            return new Table("Καθολικό", List.of("Κίνηση", "Χρόνος", "Τύπος", "Μέθοδος", "Ποσό (€)", "Κράτηση", "Πρακτορείο", "Αναφορά τράπεζας", "Αιτιολογία", "Αντιλογίζει"), rows);
        });
    }

    /** FR-SV-06: οικονομική καρτέλα πρακτορείου (χρέωση, πίστωση, υπόλοιπο). */
    public Table agencyStatement(String agencyCode) {
        return ctx.db.read(() -> {
            List<List<String>> rows = new ArrayList<>();
            BigDecimal bal = BigDecimal.ZERO;
            for (FinancialTransaction t : ctx.db.ledger.findWhere(x -> agencyCode.equals(x.agencyCode())).stream()
                    .sorted(Comparator.comparing(FinancialTransaction::timestamp).thenComparing(FinancialTransaction::transactionId)).toList()) {
                BigDecimal debit = t.type() == TransactionType.AGENCY_CHARGE ? t.amount() : BigDecimal.ZERO;
                BigDecimal credit = t.type() == TransactionType.AGENCY_CREDIT || t.type() == TransactionType.AGENCY_DEPOSIT ? t.amount() : BigDecimal.ZERO;
                if (t.type() == TransactionType.REVERSAL) credit = t.amount().negate();
                bal = bal.add(debit).subtract(credit);
                rows.add(List.of(t.timestamp().toString().replace('T', ' '), n(debit), n(credit), nz(t.reason()), nz(t.bookingCode()), n(bal)));
            }
            return new Table("Καρτέλα " + agencyCode, List.of("Ημ/νία", "Χρέωση", "Πίστωση", "Αιτιολογία", "Κράτηση", "Υπόλοιπο (οφειλή)"), rows);
        });
    }
    private static String nz(String s) { return s == null ? "" : s; }
}
