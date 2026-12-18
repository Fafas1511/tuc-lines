package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.config.CompanyConfig;
import gr.tuc.tuclines.integration.ILegacyDataSource;
import gr.tuc.tuclines.model.*;
import gr.tuc.tuclines.service.LegacyImporter;
import gr.tuc.tuclines.service.ReportService;
import gr.tuc.tuclines.service.policy.Policies;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;

/** Οθόνες Διαχειριστή (UC-14..UC-20). */
public class AdminView extends JPanel implements MainFrame.Refreshable {
    private final AppServices s;
    private final JTabbedPane tabs = new JTabbedPane();

    public AdminView(AppServices s) {
        super(new BorderLayout());
        this.s = s;
        tabs.addTab("Προσομοίωση", new SimulationTab(s));
        tabs.addTab("Δρομολόγια", new TripsTab());
        tabs.addTab("Πρότυπα", new TemplatesTab());
        tabs.addTab("Στόλος & Λιμάνια", new FleetTab());
        tabs.addTab("Τιμές & Προσφορές", new PricesTab());
        tabs.addTab("Πρακτορεία", new AgenciesTab());
        tabs.addTab("Καιρός", new WeatherTab());
        tabs.addTab("Παράμετροι", new SettingsTab());
        tabs.addTab("Αναφορές", new ReportsTab());
        tabs.addTab("Εισαγωγή", new ImportTab());
        tabs.addTab("Ειδοποιήσεις", new AlertsTab());
        tabs.addChangeListener(e -> refresh());
        add(tabs, BorderLayout.CENTER);
    }
    @Override public void refresh() { if (tabs.getSelectedComponent() instanceof MainFrame.Refreshable r) r.refresh(); }

    // ================================================================== Δρομολόγια (UC-16)
    class TripsTab extends JPanel implements MainFrame.Refreshable {
        final JTextField from = new JTextField(10), to = new JTextField(10);
        final Ui.Model m = new Ui.Model("Δρομολόγιο", "Γραμμή", "Αναχώρηση", "Πλοίο", "Κατάσταση", "Καθυστ.", "Κατάστρ.", "Θέσεις", "Καμπ2", "Καμπ4", "ΙΧ", "Μοτο", "Φορτ.", "Κρατήσεις");
        final JTable t = Ui.table(m);
        TripsTab() {
            super(new BorderLayout(6, 6));
            from.setText(Ui.date(s.ctx.now().toLocalDate()));
            to.setText(Ui.date(s.ctx.now().toLocalDate().plusDays(3)));
            add(Ui.flow(new JLabel("Από"), from, new JLabel("Έως"), to, Ui.button("Προβολή", this::refresh),
                    Ui.button("Παραγωγή από πρότυπα", this::generate)), BorderLayout.NORTH);
            add(new JScrollPane(t), BorderLayout.CENTER);
            add(Ui.flow(Ui.button("Τροποποίηση (ώρα / πλοίο)", this::modify), Ui.button("Ακύρωση δρομολογίου", this::cancel)), BorderLayout.SOUTH);
        }
        public void refresh() {
            Ui.act(this, () -> {
                m.clear();
                for (Trip x : s.admin.trips(Ui.parseDate(from.getText(), "Από"), Ui.parseDate(to.getText(), "Έως"))) {
                    long n = s.ctx.db.read(() -> s.ctx.db.bookings.findByTrip(x.getTripId()).stream().filter(Booking::isActive).count());
                    m.add(x, x.getTripId(), x.getFromPort() + "→" + x.getToPort(), Ui.dt(x.getDepartureDateTime()), x.getShipCode(), x.getStatus().name(),
                            x.getDelayMinutes() > 0 ? "+" + x.getDelayMinutes() + "'" : "",
                            av(x, AccommodationType.DECK), av(x, AccommodationType.NUMBERED_SEAT), av(x, AccommodationType.CABIN_2BED), av(x, AccommodationType.CABIN_4BED),
                            x.available(VehicleCategory.CAR) + "/" + x.capacity(VehicleCategory.CAR), x.available(VehicleCategory.MOTORCYCLE) + "/" + x.capacity(VehicleCategory.MOTORCYCLE),
                            x.available(VehicleCategory.TRUCK) + "/" + x.capacity(VehicleCategory.TRUCK), n);
                }
                m.done();
            });
        }
        String av(Trip x, AccommodationType a) { return x.available(a) + "/" + x.capacity(a); }
        void generate() {
            Ui.act(this, () -> {
                int n = s.admin.generateTrips(Ui.parseDate(from.getText(), "Από"), Ui.parseDate(to.getText(), "Έως"), null);
                Ui.info(this, "Δημιουργήθηκαν " + n + " νέα δρομολόγια (τα υπάρχοντα δεν αλλάζουν).");
                refresh();
            });
        }
        void modify() {
            if (!(m.ref(t) instanceof Trip x)) { Ui.info(this, "Επιλέξτε δρομολόγιο"); return; }
            JTextField time = new JTextField(Ui.TIME.format(x.getDepartureDateTime()), 6);
            JComboBox<Ship> ship = new JComboBox<>(s.ctx.db.read(() -> s.ctx.db.ships.findAll()).toArray(Ship[]::new));
            s.ctx.db.ships.find(x.getShipCode()).ifPresent(ship::setSelectedItem);
            if (JOptionPane.showConfirmDialog(this, Ui.form("Ώρα αναχώρησης (ΩΩ:ΛΛ)", time, "Πλοίο", ship), "Τροποποίηση " + x.getTripId(), JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.act(this, () -> {
                    LocalTime lt = LocalTime.parse(time.getText().trim());
                    Ship sh = (Ship) ship.getSelectedItem();
                    s.admin.modifyTrip(x.getTripId(), lt, sh.getShipCode().equals(x.getShipCode()) ? null : sh.getShipCode());
                    refresh();
                });
        }
        void cancel() {
            if (!(m.ref(t) instanceof Trip x)) { Ui.info(this, "Επιλέξτε δρομολόγιο"); return; }
            String reason = JOptionPane.showInputDialog(this, "Αιτιολογία ακύρωσης του " + x.getTripId() + " (όλες οι κρατήσεις θα επιστραφούν 100%):");
            if (reason != null) Ui.background(this, () -> { s.admin.cancelTripManually(s.ops, s.payments, x.getTripId(), reason); return null; }, r -> refresh());
        }
    }

    // ================================================================== Πρότυπα (UC-15)
    class TemplatesTab extends JPanel implements MainFrame.Refreshable {
        final Ui.Model m = new Ui.Model("Κωδικός", "Γραμμή", "Από", "Προς", "Πλοίο", "Ώρα", "Ημέρες Δ→Κ", "Περίοδος");
        final JTable t = Ui.table(m);
        TemplatesTab() {
            super(new BorderLayout(6, 6));
            add(new JScrollPane(t), BorderLayout.CENTER);
            add(Ui.flow(Ui.button("+ Νέο", () -> edit(null)), Ui.button("Επεξεργασία", () -> { if (m.ref(t) instanceof ScheduleTemplate x) edit(x); }),
                    Ui.button("Διαγραφή", () -> { if (m.ref(t) instanceof ScheduleTemplate x && Ui.confirm(this, "Διαγραφή προτύπου " + x.getTemplateId() + "; (τα ήδη παραγμένα δρομολόγια μένουν)"))
                        Ui.act(this, () -> { s.admin.deleteTemplate(x.getTemplateId()); refresh(); }); })), BorderLayout.SOUTH);
            refresh();
        }
        public void refresh() {
            m.clear();
            for (ScheduleTemplate x : s.ctx.db.read(() -> s.ctx.db.templates.findAll()))
                m.add(x, x.getTemplateId(), x.getRouteId(), x.getFromPort(), x.getToPort(), x.getShipCode(), x.getDepartureTime().toString(), x.getDaysOfWeek(),
                        Ui.date(x.getPeriodStart()) + " – " + Ui.date(x.getPeriodEnd()));
            m.done();
        }
        void edit(ScheduleTemplate x) {
            JTextField id = new JTextField(x == null ? "" : x.getTemplateId(), 8), time = new JTextField(x == null ? "21:00" : x.getDepartureTime().toString(), 6),
                    days = new JTextField(x == null ? "1111111" : x.getDaysOfWeek(), 8), a = new JTextField(x == null ? "" : Ui.date(x.getPeriodStart()), 10),
                    b = new JTextField(x == null ? "" : Ui.date(x.getPeriodEnd()), 10);
            id.setEditable(x == null);
            JComboBox<Route> route = new JComboBox<>(s.ctx.db.read(() -> s.ctx.db.routes.findAll()).toArray(Route[]::new));
            JComboBox<String> dir = new JComboBox<>(new String[]{"A → B", "B → A"});
            JComboBox<Ship> ship = new JComboBox<>(s.ctx.db.read(() -> s.ctx.db.ships.findAll()).toArray(Ship[]::new));
            if (x != null) {
                s.ctx.db.routes.find(x.getRouteId()).ifPresent(route::setSelectedItem);
                dir.setSelectedIndex(s.ctx.db.routes.find(x.getRouteId()).map(r -> r.getPortA().equals(x.getFromPort()) ? 0 : 1).orElse(0));
                s.ctx.db.ships.find(x.getShipCode()).ifPresent(ship::setSelectedItem);
            }
            if (JOptionPane.showConfirmDialog(this, Ui.form("Κωδικός", id, "Γραμμή", route, "Κατεύθυνση", dir, "Πλοίο", ship, "Ώρα (ΩΩ:ΛΛ)", time,
                    "Ημέρες (Δ→Κ, π.χ. 1010101)", days, "Από", a, "Έως", b), "Πρότυπο δρομολογίου", JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.act(this, () -> {
                    Route r = (Route) route.getSelectedItem();
                    boolean ab = dir.getSelectedIndex() == 0;
                    s.admin.saveTemplate(new ScheduleTemplate(id.getText().trim(), r.getRouteId(), ab ? r.getPortA() : r.getPortB(), ab ? r.getPortB() : r.getPortA(),
                            ((Ship) ship.getSelectedItem()).getShipCode(), LocalTime.parse(time.getText().trim()), days.getText().trim(),
                            Ui.parseDate(a.getText(), "Από"), Ui.parseDate(b.getText(), "Έως")));
                    refresh();
                });
        }
    }

    // ================================================================== Στόλος & Λιμάνια (UC-14)
    class FleetTab extends JPanel implements MainFrame.Refreshable {
        final Ui.Model ships = new Ui.Model("Κωδικός", "Όνομα", "Τύπος", "Ταχύπλοο", "Κατάστρωμα", "Θέσεις", "Καμπ2", "Καμπ4", "ΙΧ", "Μοτο", "Τροχόσπ.", "Φορτηγά", "Σε υπηρεσία");
        final Ui.Model ports = new Ui.Model("Κωδικός", "Όνομα", "Νησί", "Ενεργό");
        final JTable st = Ui.table(ships), pt = Ui.table(ports);
        FleetTab() {
            super(new GridLayout(2, 1, 6, 6));
            JPanel a = new JPanel(new BorderLayout());
            a.add(new JScrollPane(st), BorderLayout.CENTER);
            a.add(Ui.flow(Ui.button("Επεξεργασία χωρητικοτήτων", this::editShip)), BorderLayout.SOUTH);
            JPanel b = new JPanel(new BorderLayout());
            b.add(new JScrollPane(pt), BorderLayout.CENTER);
            b.add(Ui.flow(Ui.button("Ενεργοποίηση / απενεργοποίηση λιμανιού", () -> {
                if (ports.ref(pt) instanceof Port p) Ui.act(this, () -> { p.setActive(!p.isActive()); s.admin.savePort(p); refresh(); });
            })), BorderLayout.SOUTH);
            add(a); add(b);
            refresh();
        }
        public void refresh() {
            ships.clear();
            for (Ship x : s.ctx.db.read(() -> s.ctx.db.ships.findAll()))
                ships.add(x, x.getShipCode(), x.getName(), x.getTypeDescription(), x.isHighSpeed() ? "✔" : "", x.getDeckCapacity(), x.unitCount(AccommodationType.NUMBERED_SEAT),
                        x.unitCount(AccommodationType.CABIN_2BED), x.unitCount(AccommodationType.CABIN_4BED), x.getCarCapacity(), x.getMotoCapacity(), x.getCamperCapacity(),
                        x.getTruckCapacity(), x.isInService() ? "✔" : "");
            ships.done();
            ports.clear();
            for (Port p : s.ctx.db.read(() -> s.ctx.db.ports.findAll())) ports.add(p, p.getPortCode(), p.getName(), p.getIsland() == null ? "" : p.getIsland(), p.isActive() ? "✔" : "");
            ports.done();
        }
        void editShip() {
            if (!(ships.ref(st) instanceof Ship x)) { Ui.info(this, "Επιλέξτε πλοίο"); return; }
            JSpinner deck = sp(x.getDeckCapacity()), car = sp(x.getCarCapacity()), moto = sp(x.getMotoCapacity()), camper = sp(x.getCamperCapacity()), truck = sp(x.getTruckCapacity());
            JCheckBox hs = new JCheckBox("Ταχύπλοο", x.isHighSpeed()), inService = new JCheckBox("Σε υπηρεσία", x.isInService());
            if (JOptionPane.showConfirmDialog(this, Ui.form("Κατάστρωμα", deck, "ΙΧ", car, "Μοτοσυκλέτες", moto, "Τροχόσπιτα", camper, "Φορτηγά", truck, "", hs, "", inService),
                    x.getName(), JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.act(this, () -> {
                    x.setDeckCapacity((Integer) deck.getValue()); x.setCarCapacity((Integer) car.getValue()); x.setMotoCapacity((Integer) moto.getValue());
                    x.setCamperCapacity((Integer) camper.getValue()); x.setTruckCapacity((Integer) truck.getValue()); x.setHighSpeed(hs.isSelected()); x.setInService(inService.isSelected());
                    s.admin.saveShip(x);
                    Ui.info(this, "Αποθηκεύτηκε. Οι νέες χωρητικότητες ισχύουν για τα δρομολόγια που θα παραχθούν από εδώ και πέρα.");
                    refresh();
                });
        }
        JSpinner sp(int v) { return new JSpinner(new SpinnerNumberModel(v, 0, 5000, 1)); }
    }

    // ================================================================== Τιμές & Προσφορές (FR-PRIC-08/09)
    class PricesTab extends JPanel implements MainFrame.Refreshable {
        final Ui.Model tariffs = new Ui.Model("Γραμμή", "Περίοδος", "Κατηγορία", "Τιμή με ΦΠΑ");
        final Ui.Model promos = new Ui.Model("Κωδικός", "Έκπτωση %", "Από", "Έως");
        final JTable tt = Ui.table(tariffs), pt = Ui.table(promos);
        PricesTab() {
            super(new GridLayout(1, 2, 8, 0));
            JPanel a = new JPanel(new BorderLayout());
            a.add(new JScrollPane(tt), BorderLayout.CENTER);
            a.add(Ui.flow(Ui.button("Αλλαγή τιμής", this::editTariff), Ui.button("+ Νέα τιμή", this::newTariff)), BorderLayout.SOUTH);
            JPanel b = new JPanel(new BorderLayout());
            b.add(new JScrollPane(pt), BorderLayout.CENTER);
            b.add(Ui.flow(Ui.button("+ Νέος κωδικός", this::newPromo), Ui.button("Διαγραφή", () -> {
                if (promos.ref(pt) instanceof PromoCode p) Ui.act(this, () -> { s.admin.deletePromo(p.code()); refresh(); });
            })), BorderLayout.SOUTH);
            add(a); add(b);
            refresh();
        }
        public void refresh() {
            tariffs.clear();
            for (TariffItem x : s.ctx.db.read(() -> s.ctx.db.tariffs.findAll()).stream().sorted(Comparator.comparing(TariffItem::key)).toList())
                tariffs.add(x, x.routeId(), x.highSeason() ? "Υψηλή" : "Χαμηλή", label(x.category()), Ui.money(x.price()));
            tariffs.done();
            promos.clear();
            for (PromoCode p : s.ctx.db.read(() -> s.ctx.db.promoCodes.findAll()))
                promos.add(p, p.code(), p.discountPercentage().stripTrailingZeros().toPlainString(), Ui.date(p.validFrom()), Ui.date(p.validTo()));
            promos.done();
        }
        String label(String c) {
            try { return AccommodationType.valueOf(c).label; } catch (IllegalArgumentException e) { return VehicleCategory.valueOf(c).label; }
        }
        void editTariff() {
            if (!(tariffs.ref(tt) instanceof TariffItem x)) { Ui.info(this, "Επιλέξτε τιμή"); return; }
            String v = JOptionPane.showInputDialog(this, "Νέα τιμή για " + x.routeId() + " / " + label(x.category()) + " (οι πληρωμένες κρατήσεις δεν επηρεάζονται):", x.price().toPlainString());
            if (v != null) Ui.act(this, () -> { s.admin.saveTariff(x.routeId(), x.highSeason(), x.category(), Ui.parseMoney(v, "Τιμή")); refresh(); });
        }
        void newTariff() {
            JComboBox<Route> r = new JComboBox<>(s.ctx.db.read(() -> s.ctx.db.routes.findAll()).toArray(Route[]::new));
            JComboBox<String> season = new JComboBox<>(new String[]{"Υψηλή", "Χαμηλή"});
            JComboBox<String> cat = new JComboBox<>();
            for (AccommodationType a : AccommodationType.values()) cat.addItem(a.name());
            for (VehicleCategory v : VehicleCategory.values()) cat.addItem(v.name());
            JTextField price = new JTextField(8);
            if (JOptionPane.showConfirmDialog(this, Ui.form("Γραμμή", r, "Περίοδος", season, "Κατηγορία", cat, "Τιμή", price), "Νέα τιμή", JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.act(this, () -> { s.admin.saveTariff(((Route) r.getSelectedItem()).getRouteId(), season.getSelectedIndex() == 0, (String) cat.getSelectedItem(), Ui.parseMoney(price.getText(), "Τιμή")); refresh(); });
        }
        void newPromo() {
            JTextField code = new JTextField(12), pct = new JTextField(5), a = new JTextField(Ui.date(s.ctx.now().toLocalDate()), 10), b = new JTextField(10);
            if (JOptionPane.showConfirmDialog(this, Ui.form("Κωδικός", code, "Έκπτωση %", pct, "Ισχύει από", a, "έως", b), "Κωδικός προσφοράς", JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.act(this, () -> { s.admin.savePromo(code.getText(), Ui.parseMoney(pct.getText(), "Ποσοστό"), Ui.parseDate(a.getText(), "Από"), Ui.parseDate(b.getText(), "Έως")); refresh(); });
        }
    }

    // ================================================================== Πρακτορεία (FR-AGNC-10/11, UC-21)
    class AgenciesTab extends JPanel implements MainFrame.Refreshable {
        final Ui.Model ag = new Ui.Model("Κωδικός", "Επωνυμία", "Προμήθεια %", "Μεγάλο", "Πιστωτικό όριο", "Οφειλή", "Διαθέσιμο");
        final Ui.Model rq = new Ui.Model("Αίτημα", "Πρακτορείο", "Τύπος", "Αναφορά", "Δημιουργία", "Επεξεργασία", "Αποτέλεσμα", "Κράτηση", "Αιτιολογία", "Στάλθηκε");
        final JTable at = Ui.table(ag), rt = Ui.table(rq);
        AgenciesTab() {
            super(new GridLayout(2, 1, 6, 6));
            JPanel a = new JPanel(new BorderLayout());
            a.add(new JScrollPane(at), BorderLayout.CENTER);
            a.add(Ui.flow(Ui.button("Όριο / προμήθεια", this::edit)), BorderLayout.SOUTH);
            JPanel b = new JPanel(new BorderLayout());
            b.add(new JLabel("  Αιτήματα πρακτορείων (Agency Service)"), BorderLayout.NORTH);
            b.add(new JScrollPane(rt), BorderLayout.CENTER);
            add(a); add(b);
            refresh();
        }
        public void refresh() {
            ag.clear();
            for (Agency x : s.ctx.db.read(() -> s.ctx.db.agencies.findAll()))
                ag.add(x, x.getAgencyCode(), x.getName(), x.getCommissionPercentage().stripTrailingZeros().toPlainString(), x.isMajorAgency() ? "✔" : "",
                        Ui.money(x.getCreditLimit()), Ui.money(x.getCurrentBalanceDebt()), Ui.money(x.getAvailableCredit()));
            ag.done();
            rq.clear();
            for (AgencyRequest r : s.ctx.db.read(() -> s.ctx.db.agencyRequests.findAll()).stream()
                    .sorted(Comparator.comparing(AgencyRequest::getReceivedAt, Comparator.nullsLast(Comparator.reverseOrder()))).toList())
                rq.add(r, r.getRequestId(), r.getAgencyCode(), r.getRequestType(), r.getAgencyRef() == null ? "" : r.getAgencyRef(), Ui.dt(r.getReceivedAt()),
                        Ui.dt(r.getProcessedAt()), r.getApproved() == null ? "εκκρεμεί" : r.getApproved() ? "ACCEPTED" : "REJECTED",
                        r.getBookingCode() == null ? "" : r.getBookingCode(), r.getRejectionReason() == null ? "" : r.getRejectionReason(), r.isResultPosted() ? "✔" : "");
            rq.done();
        }
        void edit() {
            if (!(ag.ref(at) instanceof Agency x)) { Ui.info(this, "Επιλέξτε πρακτορείο"); return; }
            JTextField limit = new JTextField(x.getCreditLimit().toPlainString(), 10), comm = new JTextField(x.getCommissionPercentage().toPlainString(), 5);
            JCheckBox major = new JCheckBox("Μεγάλο πρακτορείο (προτεραιότητα)", x.isMajorAgency());
            if (JOptionPane.showConfirmDialog(this, Ui.form("Πιστωτικό όριο (5.000–20.000 €)", limit, "Προμήθεια %", comm, "", major), x.getName(), JOptionPane.OK_CANCEL_OPTION) == 0)
                Ui.act(this, () -> { s.admin.saveAgency(x.getAgencyCode(), Ui.parseMoney(limit.getText(), "Όριο"), Ui.parseMoney(comm.getText(), "Προμήθεια"), major.isSelected()); refresh(); });
        }
    }

    // ================================================================== Καιρός (UC-23)
    class WeatherTab extends JPanel implements MainFrame.Refreshable {
        final Ui.Model m = new Ui.Model("Δελτίο", "Λιμάνι", "Έκδοση", "Είδος", "Bft", "Ισχύς από", "έως", "Αντικαθιστά", "Αντικαταστάθηκε", "Πάροχος");
        WeatherTab() {
            super(new BorderLayout());
            add(new JScrollPane(Ui.table(m)), BorderLayout.CENTER);
            refresh();
        }
        public void refresh() {
            m.clear();
            for (WeatherBulletin b : s.weather.recent(500))
                m.add(b, b.getBulletinId(), b.getPortCode(), Ui.dt(b.getIssuedAt()), b.getKind() == WeatherBulletin.Kind.DEPARTURE_BAN ? "Απαγορευτικό" : "Πρόγνωση ανέμου",
                        b.getWindBft() == null ? "" : b.getWindBft(), Ui.dt(b.getValidFrom()), Ui.dt(b.getValidTo()), b.getSupersedes() == null ? "" : b.getSupersedes(),
                        b.isSuperseded() ? "✔" : "", b.getProvider());
            m.done();
        }
    }

    // ================================================================== Παράμετροι (CompanyConfig – Singleton)
    class SettingsTab extends JPanel implements MainFrame.Refreshable {
        final JSpinner margin = new JSpinner(new SpinnerNumberModel(0, 0, 10, 1)), hs = new JSpinner(new SpinnerNumberModel(7, 1, 12, 1)),
                conv = new JSpinner(new SpinnerNumberModel(8, 1, 12, 1)), delay = new JSpinner(new SpinnerNumberModel(3, 1, 12, 1));
        final JComboBox<String> provider = new JComboBox<>(new String[]{"METEOSUB", "EMY"}), wPolicy = new JComboBox<>(Policies.WEATHER),
                priority = new JComboBox<>(Policies.PRIORITY), refund = new JComboBox<>(Policies.REFUND),
                cardProvider = new JComboBox<>(new String[]{"PELAGOS", "ERMIS"});
        final JCheckBox bedSale = new JCheckBox("Ιούλιο–Αύγουστο: διάθεση 4κλινων καμπινών ανά κρεβάτι (ίδιο φύλο, ¼ της τιμής)");
        final JTextField fee = new JTextField(6);
        SettingsTab() {
            super(new BorderLayout());
            add(Ui.form("Όριο ασφαλείας λιμένα (%) – θέσεις μόνο για απευθείας πωλήσεις", margin,
                    "Ταχύπλοα: ακύρωση από (Bft)", hs, "Συμβατικά: καθυστέρηση από (Bft)", conv, "Μέγιστη αναμονή πριν την ακύρωση (ώρες)", delay,
                    "Πάροχος καιρού (Adapter)", provider, "Πολιτική καιρού (Strategy)", wPolicy, "Προτεραιότητα αιτημάτων πρακτορείων (Strategy)", priority,
                    "Πολιτική επιστροφών (Strategy)", refund, "Πάροχος πληρωμών καρτών (IRIS: πάντα ErmisGate)", cardProvider,
                    "Κρεβάτι σε 4κλινη (FR-ADM-07)", bedSale,
                    "Τέλος υπηρεσίας ανά επιβάτη (€)", fee,
                    "", Ui.button("Αποθήκευση", this::save)), BorderLayout.NORTH);
            refresh();
        }
        public void refresh() {
            CompanyConfig c = CompanyConfig.getInstance();
            margin.setValue(c.getPortSafetyMarginPercent()); hs.setValue(c.getHighSpeedMaxBeaufort()); conv.setValue(c.getConventionalWarnBeaufort());
            delay.setValue(c.getMaxDelayHours()); provider.setSelectedItem(c.getWeatherProvider()); wPolicy.setSelectedItem(c.getWeatherPolicy());
            priority.setSelectedItem(c.getAgencyPriorityRule()); refund.setSelectedItem(c.getRefundPolicy());
            cardProvider.setSelectedItem(c.getCardPaymentProvider());
            bedSale.setSelected(c.isBedSaleEnabled()); fee.setText(c.getServiceFee().toPlainString());
        }
        void save() {
            Ui.act(this, () -> {
                BigDecimal f = Ui.parseMoney(fee.getText(), "Τέλος");
                s.admin.updateConfig(() -> {
                    CompanyConfig c = CompanyConfig.getInstance();
                    c.setPortSafetyMarginPercent((Integer) margin.getValue()); c.setHighSpeedMaxBeaufort((Integer) hs.getValue());
                    c.setConventionalWarnBeaufort((Integer) conv.getValue()); c.setMaxDelayHours((Integer) delay.getValue());
                    c.setWeatherProvider((String) provider.getSelectedItem()); c.setWeatherPolicy((String) wPolicy.getSelectedItem());
                    c.setAgencyPriorityRule((String) priority.getSelectedItem()); c.setRefundPolicy((String) refund.getSelectedItem()); c.setServiceFee(f);
                    c.setCardPaymentProvider((String) cardProvider.getSelectedItem());
                    c.setBedSaleEnabled(bedSale.isSelected());
                });
                Ui.info(this, "Οι παράμετροι αποθηκεύτηκαν και ισχύουν αμέσως.");
            });
        }
    }

    // ================================================================== Αναφορές (UC-18)
    class ReportsTab extends JPanel implements MainFrame.Refreshable {
        final JComboBox<String> type = new JComboBox<>(new String[]{"Ημερήσιες πωλήσεις", "Πληρότητα πλοίων", "Καθολικό πληρωμών/επιστροφών", "Καρτέλα πρακτορείου"});
        final JComboBox<String> agency = new JComboBox<>();
        final JTextField from = new JTextField(10), to = new JTextField(10);
        final JTable table = new JTable();
        ReportService.Table current;
        ReportsTab() {
            super(new BorderLayout(6, 6));
            from.setText(Ui.date(s.ctx.now().toLocalDate().minusDays(7)));
            to.setText(Ui.date(s.ctx.now().toLocalDate().plusDays(7)));
            s.ctx.db.read(() -> s.ctx.db.agencies.findAll()).forEach(a -> agency.addItem(a.getAgencyCode()));
            table.setAutoCreateRowSorter(true);
            add(Ui.flow(type, new JLabel("Από"), from, new JLabel("Έως"), to, new JLabel("Πρακτορείο"), agency,
                    Ui.button("Προβολή", this::refresh), Ui.button("Εξαγωγή CSV", this::export)), BorderLayout.NORTH);
            add(new JScrollPane(table), BorderLayout.CENTER);
        }
        public void refresh() {
            Ui.act(this, () -> {
                LocalDate a = Ui.parseDate(from.getText(), "Από"), b = Ui.parseDate(to.getText(), "Έως");
                current = switch (type.getSelectedIndex()) {
                    case 0 -> s.reports.dailySales(a, b);
                    case 1 -> s.reports.occupancy(a, b);
                    case 2 -> s.reports.ledger(a, b);
                    default -> s.reports.agencyStatement((String) agency.getSelectedItem());
                };
                Ui.Model m = new Ui.Model(current.header().toArray(String[]::new));
                for (var r : current.rows()) m.add(r, r.toArray());
                m.done();
                table.setModel(m);
            });
        }
        void export() {
            if (current == null) refresh();
            if (current == null) return;
            JFileChooser fc = new JFileChooser();
            fc.setSelectedFile(new java.io.File(current.title().replace(' ', '_') + ".csv"));
            if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION)
                Ui.act(this, () -> {
                    try { Files.writeString(fc.getSelectedFile().toPath(), current.toCsv(), StandardCharsets.UTF_8); Ui.info(this, "Εξήχθη: " + fc.getSelectedFile()); }
                    catch (java.io.IOException e) { throw new IllegalStateException(e.getMessage()); }
                });
        }
    }

    // ================================================================== Εισαγωγή (UC-17)
    class ImportTab extends JPanel implements MainFrame.Refreshable {
        final JTextArea out = new JTextArea();
        ImportTab() {
            super(new BorderLayout(6, 6));
            out.setEditable(false);
            add(Ui.flow(Ui.button("Εισαγωγή από τον mock server", () -> run(s.remoteLegacy())),
                    Ui.button("Εισαγωγή από φάκελο…", () -> {
                        JFileChooser fc = new JFileChooser(Path.of("data", "legacy").toFile());
                        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) run(s.localLegacy(fc.getSelectedFile().toPath()));
                    }), new JLabel("Τα υπάρχοντα στοιχεία με ίδιο κωδικό ενημερώνονται· κρατήσεις και κινήσεις δεν αλλάζουν.")), BorderLayout.NORTH);
            add(new JScrollPane(out), BorderLayout.CENTER);
        }
        void run(ILegacyDataSource src) {
            out.setText("Εισαγωγή από " + src.description() + "…\n");
            Ui.background(this, () -> {
                try { return new LegacyImporter(s.ctx).importAll(src).summary(); }
                catch (Exception e) { throw new IllegalStateException(e.getMessage()); }
            }, out::append);
        }
        public void refresh() { }
    }

    // ================================================================== Ειδοποιήσεις διαχειριστή
    class AlertsTab extends JPanel implements MainFrame.Refreshable {
        final Ui.Model m = new Ui.Model("Ημ/νία", "Κανάλι", "Παραλήπτης", "Κράτηση", "Μήνυμα");
        AlertsTab() {
            super(new BorderLayout());
            add(new JLabel("  Όλες οι ειδοποιήσεις του συστήματος (audit log, FR-NOTIF-05) – νεότερες πρώτα"), BorderLayout.NORTH);
            add(new JScrollPane(Ui.table(m)), BorderLayout.CENTER);
            refresh();
        }
        public void refresh() {
            m.clear();
            for (NotificationRecord n : s.ctx.db.read(() -> s.ctx.db.notifications.findAll()).stream()
                    .sorted(Comparator.comparing(NotificationRecord::sentAt).reversed()).limit(1000).toList())
                m.add(n, Ui.dt(n.sentAt()), n.channel().name(), n.recipientAddress(), n.bookingCode() == null ? "" : n.bookingCode(), n.messageBody());
            m.done();
        }
    }
}
