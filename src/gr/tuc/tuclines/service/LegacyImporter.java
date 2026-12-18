package gr.tuc.tuclines.service;

import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.integration.ILegacyDataSource;
import gr.tuc.tuclines.integration.ServiceUnavailableException;
import gr.tuc.tuclines.model.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * UC-17 / FR-ADM-06: εισαγωγή αρχικών δεδομένων από τα αρχεία TUCRES v2.3 του παλιού προγράμματος
 * (διαχωριστικό ';', δεκαδικά με κόμμα, Ν/Ο, ΗΗ/ΜΜ/ΕΕΕΕ, ΩΩΛΛ, μάσκα ημερών Δ→Κ). Το παλιό σύστημα δεν είναι
 * πάντα συνεπές: κάθε γραμμή ελέγχεται και οι ασυνέπειες καταγράφονται ως προειδοποιήσεις.
 */
public class LegacyImporter {
    public record Report(Map<String, Integer> counts, List<String> warnings) {
        public String summary() {
            StringBuilder sb = new StringBuilder("Εισαγωγή ολοκληρώθηκε:\n");
            counts.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(v).append('\n'));
            if (!warnings.isEmpty()) {
                sb.append("Προειδοποιήσεις (").append(warnings.size()).append("):\n");
                warnings.forEach(w -> sb.append("  • ").append(w).append('\n'));
            }
            return sb.toString();
        }
    }
    private record Table(String name, List<String> header, List<String[]> rows) { }

    static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private final ServiceContext ctx;
    private final List<String> warnings = new ArrayList<>();
    private final Map<String, Integer> counts = new LinkedHashMap<>();

    public LegacyImporter(ServiceContext ctx) { this.ctx = ctx; }

    public Report importAll(ILegacyDataSource src) throws ServiceUnavailableException {
        // Ανάγνωση όλων ΠΡΙΝ από οποιαδήποτε αλλαγή: αποτυχία ανάγνωσης = καμία μερική εισαγωγή
        Map<String, Table> t = new LinkedHashMap<>();
        for (String f : List.of("LIMENES", "PLOIA", "THESEIS", "GRAMMES", "PROGRAMMA", "EPOXES", "TIMES", "PRAKTOREIA", "PELATES"))
            t.put(f, parse(f, src.read(f + ".DAT")));
        ctx.db.tx(() -> {
            ports(t.get("LIMENES"));
            ships(t.get("PLOIA"), t.get("THESEIS"));
            routes(t.get("GRAMMES"));
            templates(t.get("PROGRAMMA"));
            seasons(t.get("EPOXES"));
            tariffs(t.get("TIMES"));
            agencies(t.get("PRAKTOREIA"));
            customers(t.get("PELATES"));
        });
        return new Report(counts, warnings);
    }

    // ------------------------------------------------------------------ TUCRES parser
    Table parse(String name, String text) {
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        if (lines.length < 2 || !lines[0].startsWith("#TUCRES")) throw new BusinessException(name + ": δεν είναι αρχείο TUCRES");
        int declared = -1;
        for (String part : lines[0].split(";")) if (part.startsWith("ROWS=")) declared = Integer.parseInt(part.substring(5).trim());
        List<String> header = Arrays.asList(lines[1].split(";", -1));
        List<String[]> rows = new ArrayList<>();
        boolean eof = false;
        for (int i = 2; i < lines.length; i++) {
            String l = lines[i];
            if (l.isBlank()) continue;
            if (l.startsWith("#EOF")) { eof = true; break; }
            String[] f = l.split(";", -1);
            if (f.length != header.size()) { warn(name + " γραμμή " + (i + 1) + ": " + f.length + " πεδία αντί για " + header.size() + " – παραλείφθηκε"); continue; }
            for (int k = 0; k < f.length; k++) f[k] = f[k].trim();
            rows.add(f);
        }
        if (!eof) warn(name + ": λείπει το #EOF (πιθανώς κομμένο αρχείο)");
        if (declared >= 0 && declared != rows.size()) warn(name + ": η κεφαλίδα δηλώνει ROWS=" + declared + " αλλά βρέθηκαν " + rows.size());
        return new Table(name, header, rows);
    }
    private String col(Table t, String[] r, String c) {
        int i = t.header().indexOf(c);
        if (i < 0) throw new BusinessException(t.name() + ": λείπει η στήλη " + c);
        return r[i];
    }
    private static boolean yes(String s) { return "Ν".equalsIgnoreCase(s) || "N".equalsIgnoreCase(s); }
    private static BigDecimal dec(String s) { return new BigDecimal(s.replace(".", "").replace(',', '.')); }
    private static String title(String s) {
        if (s == null || s.isBlank()) return s;
        String low = s.toLowerCase(Locale.forLanguageTag("el"));
        StringBuilder sb = new StringBuilder();
        boolean up = true;
        for (char ch : low.toCharArray()) {
            sb.append(up ? Character.toUpperCase(ch) : ch);
            up = !Character.isLetter(ch);
        }
        return sb.toString();
    }
    private void warn(String w) { warnings.add(w); }
    private void count(String k) { counts.merge(k, 1, Integer::sum); }

    // ------------------------------------------------------------------ Οντότητες
    private void ports(Table t) {
        for (String[] r : t.rows()) {
            String code = col(t, r, "KOD");
            if (!code.matches("[A-Z]{3}")) { warn("LIMENES: μη έγκυρος κωδικός '" + code + "'"); continue; }
            Port p = new Port(code, title(col(t, r, "ONOMA")), title(col(t, r, "NISI")));
            p.setActive(yes(col(t, r, "ENERGO")));
            ctx.db.ports.save(p);
            count("Λιμάνια");
        }
    }

    private void ships(Table t, Table seats) {
        Map<String, Ship> byCode = new LinkedHashMap<>();
        Map<String, int[]> declared = new HashMap<>();
        for (String[] r : t.rows()) {
            try {
                Ship s = new Ship(col(t, r, "KOD"), title(col(t, r, "ONOMA")));
                s.setTypeDescription(col(t, r, "TYPOS"));
                s.setHighSpeed(col(t, r, "TYPOS").toUpperCase().contains("ΤΑΧΥΠΛΟΟ"));
                s.setDeckCapacity(Integer.parseInt(col(t, r, "KATASTROMA")));
                s.setCarCapacity(Integer.parseInt(col(t, r, "IX")));
                s.setMotoCapacity(Integer.parseInt(col(t, r, "MOTO")));
                s.setTruckCapacity(Integer.parseInt(col(t, r, "FORTIGA")));
                s.setInService(yes(col(t, r, "SE_YPIRESIA")));
                declared.put(s.getShipCode(), new int[]{Integer.parseInt(col(t, r, "THESEIS")), Integer.parseInt(col(t, r, "KAMP2")), Integer.parseInt(col(t, r, "KAMP4"))});
                byCode.put(s.getShipCode(), s);
            } catch (NumberFormatException e) {
                warn("PLOIA: μη αριθμητική χωρητικότητα στη γραμμή " + String.join(";", r));
            }
        }
        Set<String> seen = new HashSet<>();
        for (String[] r : seats.rows()) {
            Ship s = byCode.get(col(seats, r, "PLOIO"));
            if (s == null) { warn("THESEIS: άγνωστο πλοίο " + col(seats, r, "PLOIO")); continue; }
            AccommodationType type = AccommodationType.fromLegacy(col(seats, r, "KATIGORIA"));
            if (type == null || type == AccommodationType.DECK) { warn("THESEIS: άγνωστη κατηγορία " + col(seats, r, "KATIGORIA")); continue; }
            String num = col(seats, r, "ARITHMOS");
            if (!seen.add(s.getShipCode() + "/" + num)) { warn("THESEIS: διπλή θέση " + num + " στο " + s.getShipCode()); continue; }
            int beds = Integer.parseInt(col(seats, r, "KLINES"));
            if (type.isCabin() && beds != type.beds) warn("THESEIS: καμπίνα " + num + " (" + s.getShipCode() + ") με " + beds + " κλίνες ως " + type.legacyCode);
            s.getUnits().add(new SeatUnit(num, type, beds, yes(col(seats, r, "KONTA_ANELKYSTIRA"))));
        }
        for (Ship s : byCode.values()) {
            int[] d = declared.get(s.getShipCode());
            long seatsN = s.unitCount(AccommodationType.NUMBERED_SEAT), c2 = s.unitCount(AccommodationType.CABIN_2BED), c4 = s.unitCount(AccommodationType.CABIN_4BED);
            if (d != null && (d[0] != seatsN || d[1] != c2 || d[2] != c4))
                warn("PLOIA/THESEIS: ασυμφωνία χωρητικότητας για " + s.getShipCode() + " (δηλωμένα " + d[0] + "/" + d[1] + "/" + d[2]
                        + ", αναλυτικά " + seatsN + "/" + c2 + "/" + c4 + ") – χρησιμοποιούνται τα αναλυτικά");
            ctx.db.ships.save(s);
            count("Πλοία");
        }
    }

    private void routes(Table t) {
        for (String[] r : t.rows()) {
            String a = col(t, r, "LIMANI_A"), b = col(t, r, "LIMANI_B");
            if (ctx.db.ports.find(a).isEmpty() || ctx.db.ports.find(b).isEmpty()) { warn("GRAMMES: άγνωστο λιμάνι στη γραμμή " + col(t, r, "KOD")); continue; }
            ctx.db.routes.save(new Route(col(t, r, "KOD"), a, b, Integer.parseInt(col(t, r, "DIARKEIA_LEPTA")), col(t, r, "SYNITHES_PLOIO")));
            count("Γραμμές");
        }
    }

    private void templates(Table t) {
        for (String[] r : t.rows()) {
            String id = col(t, r, "KOD");
            Route route = ctx.db.routes.find(col(t, r, "GRAMMI")).orElse(null);
            if (route == null) { warn("PROGRAMMA " + id + ": άγνωστη γραμμή"); continue; }
            String dir = col(t, r, "KATEYTHYNSI");
            String from = "BA".equals(dir) ? route.getPortB() : route.getPortA(), to = "BA".equals(dir) ? route.getPortA() : route.getPortB();
            String ship = col(t, r, "PLOIO");
            if (ctx.db.ships.find(ship).isEmpty()) { warn("PROGRAMMA " + id + ": άγνωστο πλοίο " + ship); continue; }
            String hhmm = col(t, r, "ANAXORISI");
            String days = col(t, r, "IMERES_DTTPPSK");
            if (!days.matches("[01]{7}")) { warn("PROGRAMMA " + id + ": μη έγκυρη μάσκα ημερών " + days); continue; }
            try {
                LocalDate a = LocalDate.parse(col(t, r, "APO"), D), b = LocalDate.parse(col(t, r, "EOS"), D);
                if (b.isBefore(a)) { warn("PROGRAMMA " + id + ": η περίοδος λήγει πριν αρχίσει"); continue; }
                ctx.db.templates.save(new ScheduleTemplate(id, route.getRouteId(), from, to, ship,
                        LocalTime.of(Integer.parseInt(hhmm.substring(0, 2)), Integer.parseInt(hhmm.substring(2, 4))), days, a, b));
                count("Πρότυπα δρομολογίων");
            } catch (RuntimeException e) {
                warn("PROGRAMMA " + id + ": μη έγκυρη ημερομηνία/ώρα");
            }
        }
    }

    private void seasons(Table t) {
        for (String[] r : t.rows()) {
            if (!col(t, r, "EPOXI").startsWith("ΥΨΗΛ")) continue;
            String[] a = col(t, r, "APO_HHMM").split("/"), b = col(t, r, "EOS_HHMM").split("/");
            CompanyConfig.getInstance().setHighSeason(MonthDay.of(Integer.parseInt(a[1]), Integer.parseInt(a[0])), MonthDay.of(Integer.parseInt(b[1]), Integer.parseInt(b[0])));
            count("Περίοδοι");
        }
    }

    private void tariffs(Table t) {
        for (String[] r : t.rows()) {
            String cat = col(t, r, "KATIGORIA");
            if ("ΤΕΛΟΣ_ΥΠΗΡΕΣΙΑΣ".equals(cat)) {
                BigDecimal legacy = dec(col(t, r, "TIMI_EUR"));
                BigDecimal policy = CompanyConfig.getInstance().getServiceFee();
                if (legacy.compareTo(policy) != 0)
                    warn("TIMES: τέλος υπηρεσίας " + legacy + " € στο παλιό σύστημα· διατηρείται η πολιτική BR-05 (" + policy + " €) – αλλάζει από τις Παραμέτρους");
                continue;
            }
            String route = col(t, r, "GRAMMI");
            if (ctx.db.routes.find(route).isEmpty()) { warn("TIMES: άγνωστη γραμμή " + route); continue; }
            AccommodationType a = AccommodationType.fromLegacy(cat);
            VehicleCategory v = VehicleCategory.fromLegacy(cat);
            if (a == null && v == null) { warn("TIMES: άγνωστη κατηγορία " + cat); continue; }
            boolean high = col(t, r, "EPOXI").startsWith("ΥΨΗΛ");
            ctx.db.tariffs.save(new TariffItem(route, high, a != null ? a.name() : v.name(), ServiceContext.money(dec(col(t, r, "TIMI_EUR")))));
            count("Τιμές");
        }
    }

    private void agencies(Table t) {
        for (String[] r : t.rows()) {
            Agency a = new Agency(col(t, r, "KOD"), col(t, r, "EPONYMIA"));
            a.setVatNumber(col(t, r, "AFM")); a.setEmail(col(t, r, "EMAIL")); a.setPhone(col(t, r, "TILEFONO"));
            a.setCommissionPercentage(dec(col(t, r, "PROMITHEIA_POSOSTO")));
            a.setCreditLimit(ServiceContext.money(dec(col(t, r, "ORIO_PISTOSIS"))));
            a.setMajorAgency(a.getCommissionPercentage().compareTo(new BigDecimal("10")) >= 0);
            if (a.getCreditLimit().compareTo(new BigDecimal("5000")) < 0 || a.getCreditLimit().compareTo(new BigDecimal("20000")) > 0)
                warn("PRAKTOREIA: το πιστωτικό όριο του " + a.getAgencyCode() + " (" + a.getCreditLimit() + " €) είναι εκτός 5.000–20.000 € (BR-08) – εισάγεται ως έχει");
            ctx.db.agencies.find(a.getAgencyCode()).ifPresent(old -> a.setCurrentBalanceDebt(old.getCurrentBalanceDebt()));
            ctx.db.agencies.save(a);
            count("Πρακτορεία");
        }
    }

    private void customers(Table t) {
        Set<String> emails = new HashSet<>();
        for (String[] r : t.rows()) {
            String id = col(t, r, "KOD"), email = col(t, r, "EMAIL").toLowerCase();
            if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) { warn("PELATES " + id + ": μη έγκυρο email '" + email + "' – παραλείφθηκε"); continue; }
            if (!emails.add(email)) { warn("PELATES " + id + ": διπλό email " + email + " – παραλείφθηκε"); continue; }
            Customer c = ctx.db.customers.find(id).orElse(new Customer(id, title(col(t, r, "ONOMA")) + " " + title(col(t, r, "EPONYMO")), email));
            c.setFullName(title(col(t, r, "ONOMA")) + " " + title(col(t, r, "EPONYMO")));
            c.setEmail(email);
            c.setMobilePhone(col(t, r, "KINITO"));
            try { c.setBirthDate(LocalDate.parse(col(t, r, "IMNIA_GENNISIS"), D)); } catch (RuntimeException e) { warn("PELATES " + id + ": μη έγκυρη ημ. γέννησης"); }
            String island = col(t, r, "MONIMOS_KATOIKOS");
            c.setResidentIsland(island.isBlank() ? null : title(island));
            ctx.db.customers.save(c);
            count("Πελάτες");
        }
    }
}
