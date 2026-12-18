package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.dao.Json;
import gr.tuc.tuclines.event.DomainEvent;
import gr.tuc.tuclines.sim.SimulationEngine;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** UC-20: Έλεγχος προσομοίωσης (σενάριο, διάστημα, Έναρξη/Παύση/Συνέχεια/Βήμα/Τερματισμός) και log βημάτων. */
public class SimulationTab extends JPanel implements MainFrame.Refreshable {
    private final AppServices s;
    private final SimulationEngine engine = SimulationEngine.getInstance();
    private final JTextField start = new JTextField(16), end = new JTextField(16), clockField = new JTextField(16);
    private final JLabel status = new JLabel(), team = new JLabel("—"), key = new JLabel();
    private final JComboBox<String> scenarios = new JComboBox<>();
    private final JTextField anchor = new JTextField(10);
    private final JTextArea log = new JTextArea();
    private final JSlider speed = new JSlider(0, 5000, 1500);

    public SimulationTab(AppServices s) {
        super(new BorderLayout(8, 8));
        this.s = s;
        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        LocalDateTime now = engine.now().withMinute(0);
        start.setText(Ui.dt(engine.getSimStart() != null ? engine.getSimStart() : now));
        end.setText(Ui.dt(engine.getSimEnd() != null ? engine.getSimEnd() : now.plusDays(4)));
        clockField.setText(Ui.dt(engine.now()));
        speed.setValue(engine.getStepDelayMillis());
        speed.addChangeListener(e -> engine.setStepDelayMillis(speed.getValue()));
        key.setText(s.gateway.hasApiKey() ? "Κλειδί ομάδας: ✔ ορίστηκε" : "Κλειδί ομάδας: ✘ λείπει (config/app.properties → api.key)");
        key.setForeground(s.gateway.hasApiKey() ? Ui.OK : Ui.BAD);

        JPanel scen = Ui.form("Ομάδα / σενάριο", team, "Σενάριο", scenarios, "Ημέρα D+0 (ΕΕΕΕ-ΜΜ-ΗΗ)", anchor, "", key);
        scen.setBorder(BorderFactory.createTitledBorder("Mock server"));
        JPanel ctl = Ui.form("Έναρξη (ΗΗ/ΜΜ/ΕΕΕΕ ΩΩ:ΛΛ)", start, "Λήξη", end, "Καθυστέρηση ανά βήμα (ms)", speed, "Ώρα συστήματος", clockField);
        ctl.setBorder(BorderFactory.createTitledBorder("Προσομοίωση"));
        JPanel forms = new JPanel(new GridLayout(1, 2, 8, 0));
        forms.add(scen); forms.add(ctl);
        JPanel bars = new JPanel(new GridLayout(0, 1));
        bars.add(Ui.flow(new JLabel("Mock server:"), Ui.button("Ανάγνωση ομάδας", this::loadTeam), Ui.button("Ορισμός σεναρίου", this::setSession),
                Ui.button("Καθαρή εκτέλεση (resetRun)", this::resetRun)));
        bars.add(Ui.flow(new JLabel("Προσομοίωση:"), Ui.button("▶ Έναρξη", this::startSim), Ui.button("⏸ Παύση", engine::pause),
                Ui.button("⏵ Συνέχεια", () -> Ui.act(this, engine::resume)),
                Ui.button("⏭ Ένα βήμα", () -> Ui.background(this, () -> { engine.stepOnce(); return null; }, x -> refresh())),
                Ui.button("■ Τερματισμός", () -> Ui.background(this, () -> { engine.stop(); return null; }, x -> refresh()))));
        bars.add(Ui.flow(new JLabel("Ρολόι:"), Ui.button("Ορισμός ώρας", () -> Ui.act(this, () -> engine.setClock(Ui.parseDateTime(clockField.getText(), "Ώρα")))),
                Ui.button("Συνέχεια σε πραγματικό χρόνο", () -> Ui.act(this, engine::goLive)),
                Ui.button("Επαναφορά δεδομένων πριν την προσομοίωση", this::restore)));
        bars.add(Ui.flow(status));
        JPanel top = new JPanel(new BorderLayout());
        top.add(forms, BorderLayout.CENTER);
        top.add(bars, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(log), BorderLayout.CENTER);
        add(Ui.flow(Ui.button("Καθαρισμός log", () -> log.setText(""))), BorderLayout.SOUTH);

        // [Observer] το log της προσομοίωσης έρχεται ως γεγονότα από το νήμα της προσομοίωσης
        s.ctx.events.subscribe(e -> {
            if (e.type() == DomainEvent.Type.SIMULATION_LOG && e.message() != null)
                SwingUtilities.invokeLater(() -> { log.append(e.message() + "\n"); log.setCaretPosition(log.getDocument().getLength()); });
        });
        new Timer(1000, e -> updateStatus()).start();
        if (s.gateway.hasApiKey()) loadTeam();
    }

    private void updateStatus() {
        status.setText(engine.getMode() + " · ώρα " + Ui.dt(engine.now()) + (engine.getSimEnd() == null ? "" : " · λήξη " + Ui.dt(engine.getSimEnd()))
                + " · τελ. λήψη καιρού " + Ui.dt(engine.getLastWeatherFetch()) + " · τελ. λήψη πρακτορείων " + Ui.dt(engine.getLastAgencyFetch()));
    }
    @Override public void refresh() { updateStatus(); }

    private void startSim() {
        Ui.act(this, () -> {
            LocalDateTime a = Ui.parseDateTime(start.getText(), "Έναρξη"), b = Ui.parseDateTime(end.getText(), "Λήξη");
            if (!s.gateway.hasApiKey() && !Ui.confirm(this, "Δεν έχει οριστεί κλειδί ομάδας: η προσομοίωση θα τρέξει χωρίς καιρό/αιτήματα πρακτορείων. Συνέχεια;")) return;
            Ui.background(this, () -> { engine.start(a, b); return null; }, x -> refresh());
        });
    }

    @SuppressWarnings("unchecked")
    private void loadTeam() {
        Ui.background(this, () -> {
            try { return new Object[]{s.team.team(), s.team.scenarios()}; }
            catch (Exception e) { throw new IllegalStateException(e.getMessage()); }
        }, r -> {
            Map<String, Object> t = (Map<String, Object>) r[0];
            List<Object> sc = (List<Object>) r[1];
            team.setText(Json.str(t, "team") + " · σενάριο " + Json.str(t, "scenario") + " · D+0 " + Json.str(t, "anchor"));
            scenarios.removeAllItems();
            for (Object o : sc) scenarios.addItem(o instanceof Map<?, ?> m ? String.valueOf(m.get("id") != null ? m.get("id") : m.get("name")) : String.valueOf(o));
            scenarios.setSelectedItem(Json.str(t, "scenario"));
            anchor.setText(Json.str(t, "anchor"));
            Map<String, Object> sug = Json.map(t, "suggestedSimulation");
            if (sug != null && !engine.isRunning()) {
                LocalDateTime st = LocalDateTime.parse(Json.str(sug, "start"));
                start.setText(Ui.dt(st));
                end.setText(Ui.dt(st.plusDays(Json.integer(sug, "days", 4))));
            }
        });
    }
    private void setSession() {
        String sc = (String) scenarios.getSelectedItem();
        String an = anchor.getText().isBlank() ? null : anchor.getText().trim();
        if (an != null) Ui.act(this, () -> LocalDate.parse(an));
        Ui.background(this, () -> { try { return s.team.setSession(sc, an); } catch (Exception e) { throw new IllegalStateException(e.getMessage()); } },
                r -> { Ui.info(this, "Ορίστηκε σενάριο " + sc + (an == null ? "" : " με D+0 " + an)); loadTeam(); });
    }
    private void resetRun() {
        if (!Ui.confirm(this, "Θα διαγραφούν στον server τα αποτελέσματα και οι δηλώσεις πωλήσεων της ομάδας. Συνέχεια;")) return;
        Ui.background(this, () -> { try { return s.team.resetRun(); } catch (Exception e) { throw new IllegalStateException(e.getMessage()); } },
                r -> Ui.info(this, "Καθαρή εκτέλεση στον server."));
    }

    /** Απομόνωση (FR-SIM-04): επαναφορά των δεδομένων από το αντίγραφο που κρατήθηκε στην έναρξη της προσομοίωσης. */
    private void restore() {
        if (engine.isRunning()) { Ui.info(this, "Σταματήστε πρώτα την προσομοίωση."); return; }
        Path backups = s.ctx.db.getDir().resolveSibling("backups");
        try (Stream<Path> st = Files.exists(backups) ? Files.list(backups) : Stream.empty()) {
            List<Path> all = st.sorted().toList();
            if (all.isEmpty()) { Ui.info(this, "Δεν υπάρχουν αντίγραφα."); return; }
            Path chosen = (Path) JOptionPane.showInputDialog(this, "Αντίγραφο:", "Επαναφορά", JOptionPane.PLAIN_MESSAGE, null,
                    all.toArray(), all.get(all.size() - 1));
            if (chosen == null) return;
            if (!Ui.confirm(this, "Τα τρέχοντα δεδομένα θα αντικατασταθούν από το " + chosen.getFileName() + " και η εφαρμογή θα κλείσει. Συνέχεια;")) return;
            try (Stream<Path> files = Files.list(chosen)) {
                for (Path f : files.toList()) Files.copy(f, s.ctx.db.getDir().resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
            Ui.info(this, "Η επαναφορά ολοκληρώθηκε. Ξεκινήστε ξανά την εφαρμογή.");
            System.exit(0);
        } catch (java.io.IOException e) {
            Ui.error(this, e);
        }
    }
}
