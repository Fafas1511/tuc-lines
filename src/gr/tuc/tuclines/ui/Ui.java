package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.service.BusinessException;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Κοινά βοηθήματα των οθονών (μορφοποίηση, μηνύματα, εργασίες στο παρασκήνιο, απλό μοντέλο πίνακα). */
public final class Ui {
    private Ui() { }
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    public static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    public static final Color ACCENT = new Color(0x0B4F8A), OK = new Color(0x1E7B34), WARN = new Color(0xA15C00), BAD = new Color(0xB3261E);
    public static final Color PAGE = new Color(0xEEF2F6), CARD = Color.WHITE, LINE = new Color(0xD5DCE4), MUTED = new Color(0x5B6672),
            ACCENT_LIGHT = new Color(0xE3EEF8);

    /** Ευανάγνωστη διεπαφή (ΜΛΑ-08): βασική γραμματοσειρά 16px. */
    public static void installLookAndFeel() {
        try {
            for (UIManager.LookAndFeelInfo i : UIManager.getInstalledLookAndFeels())
                if ("Nimbus".equals(i.getName())) { UIManager.setLookAndFeel(i.getClassName()); break; }
        } catch (Exception ignored) { }
        Font base = new Font(Font.SANS_SERIF, Font.PLAIN, 16);
        for (Object k : new ArrayList<>(UIManager.getLookAndFeelDefaults().keySet()))
            if (k.toString().endsWith(".font")) UIManager.getLookAndFeelDefaults().put(k, base);
        UIManager.put("defaultFont", base);
    }

    public static String money(BigDecimal v) { return v == null ? "" : String.format("%.2f €", v).replace('.', ','); }
    public static String dt(LocalDateTime t) { return t == null ? "" : DT.format(t); }
    public static String date(LocalDate d) { return d == null ? "" : DATE.format(d); }
    public static LocalDate parseDate(String s, String field) {
        try { return LocalDate.parse(s.trim(), DATE); } catch (RuntimeException e) { throw new BusinessException(field + ": μορφή ΗΗ/ΜΜ/ΕΕΕΕ"); }
    }
    public static LocalDateTime parseDateTime(String s, String field) {
        try { return LocalDateTime.parse(s.trim(), DT); } catch (RuntimeException e) { throw new BusinessException(field + ": μορφή ΗΗ/ΜΜ/ΕΕΕΕ ΩΩ:ΛΛ"); }
    }
    public static BigDecimal parseMoney(String s, String field) {
        try { return new BigDecimal(s.trim().replace("€", "").replace(',', '.').trim()); } catch (RuntimeException e) { throw new BusinessException(field + ": μη έγκυρος αριθμός"); }
    }

    /** Αντικατάσταση των αναδυόμενων μηνυμάτων (για αυτόματη περιήγηση/ελέγχους της GUI χωρίς παράθυρα). */
    public interface Prompter { void message(String kind, String text); boolean confirm(String text); }
    public static Prompter prompter;

    /** Ελληνική ετικέτα κατάστασης κράτησης για τον πελάτη. */
    public static String status(gr.tuc.tuclines.model.BookingStatus st) {
        return switch (st) {
            case PENDING_PAYMENT -> "Αναμένει πληρωμή"; case CONFIRMED -> "Επιβεβαιωμένη"; case CHECKED_IN -> "Check-in ολοκληρώθηκε";
            case COMPLETED -> "Ολοκληρώθηκε"; case CANCELLED -> "Ακυρώθηκε"; case EXPIRED -> "Έληξε"; case NO_SHOW -> "Δεν εμφανίστηκε";
        };
    }
    public static Color statusColor(gr.tuc.tuclines.model.BookingStatus st) {
        return switch (st) {
            case PENDING_PAYMENT -> WARN; case CONFIRMED, CHECKED_IN -> OK; case CANCELLED, EXPIRED, NO_SHOW -> BAD; default -> MUTED;
        };
    }

    public static void error(Component parent, Throwable e) {
        Throwable c = e;
        while (c.getCause() != null && !(c instanceof BusinessException)) c = c.getCause();
        String msg = c instanceof BusinessException || c instanceof IllegalStateException || c instanceof IllegalArgumentException
                ? c.getMessage() : "Απρόσμενο σφάλμα: " + c;
        if (prompter != null) { prompter.message("ERROR", msg); return; }
        JOptionPane.showMessageDialog(parent, wrap(msg), "Δεν ολοκληρώθηκε", JOptionPane.WARNING_MESSAGE);
    }
    public static void info(Component parent, String msg) {
        if (prompter != null) { prompter.message("INFO", msg); return; }
        JOptionPane.showMessageDialog(parent, wrap(msg), "TUC Lines", JOptionPane.INFORMATION_MESSAGE);
    }
    public static boolean confirm(Component parent, String msg) {
        if (prompter != null) return prompter.confirm(msg);
        return JOptionPane.showConfirmDialog(parent, wrap(msg), "Επιβεβαίωση", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }
    private static Object wrap(String msg) {
        JTextArea a = new JTextArea(msg);
        a.setLineWrap(true); a.setWrapStyleWord(true); a.setEditable(false); a.setOpaque(false);
        a.setColumns(45);
        a.setSize(a.getPreferredSize());
        return a;
    }

    /** Εκτέλεση ενέργειας με χειρισμό σφαλμάτων στην ίδια ροή (σύντομες τοπικές λειτουργίες). */
    public static void act(Component parent, Runnable r) {
        try { r.run(); } catch (RuntimeException e) { error(parent, e); }
    }
    /** Εργασία στο παρασκήνιο (δίκτυο / πληρωμή) ώστε η GUI να μην «παγώνει». */
    public static <T> void background(Component parent, Supplier<T> work, Consumer<T> done) { background(parent, work, done, () -> { }); }
    /** Εργασία στο παρασκήνιο με δικό της χειρισμό σφάλματος (π.χ. μήνυμα μέσα στη φόρμα αντί για popup). */
    public static <T> void background(Component parent, Supplier<T> work, Consumer<T> done, Consumer<String> onError, Runnable always) {
        parent.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<T, Void>() {
            protected T doInBackground() { return work.get(); }
            protected void done() {
                parent.setCursor(Cursor.getDefaultCursor());
                always.run();
                try { done.accept(get()); }
                catch (Exception e) {
                    Throwable c = e;
                    while (c.getCause() != null && !(c instanceof BusinessException)) c = c.getCause();
                    onError.accept(c instanceof BusinessException || c instanceof IllegalStateException || c instanceof IllegalArgumentException
                            ? c.getMessage() : "Απρόσμενο σφάλμα: " + c);
                }
            }
        }.execute();
    }
    /** Όπως πάνω, με ενέργεια που εκτελείται πάντα στο τέλος (επιτυχία ή αποτυχία). */
    public static <T> void background(Component parent, Supplier<T> work, Consumer<T> done, Runnable always) {
        parent.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<T, Void>() {
            protected T doInBackground() { return work.get(); }
            protected void done() {
                parent.setCursor(Cursor.getDefaultCursor());
                always.run();
                try { done.accept(get()); } catch (Exception e) { error(parent, e); }
            }
        }.execute();
    }

    public static JPanel form(Object... labelAndField) {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 6, 4, 6);
        c.anchor = GridBagConstraints.WEST;
        for (int i = 0; i < labelAndField.length; i += 2) {
            c.gridx = 0; c.gridy = i / 2; c.weightx = 0; c.fill = GridBagConstraints.NONE;
            p.add(labelAndField[i] instanceof Component comp ? comp : new JLabel(String.valueOf(labelAndField[i])), c);
            c.gridx = 1; c.weightx = 1; c.fill = GridBagConstraints.HORIZONTAL;
            p.add((Component) labelAndField[i + 1], c);
        }
        return p;
    }
    public static JPanel flow(Component... cs) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        p.setOpaque(false);
        for (Component c : cs) p.add(c);
        return p;
    }
    public static JLabel title(String t) {
        JLabel l = new JLabel(t);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 20f));
        l.setForeground(ACCENT);
        l.setBorder(new EmptyBorder(6, 6, 6, 6));
        return l;
    }
    public static JButton button(String text, Runnable action) {
        JButton b = new JButton(text);
        b.addActionListener(e -> action.run());
        return b;
    }
    /** Λευκή «κάρτα» με λεπτό περίγραμμα και εσωτερικό περιθώριο. */
    public static JPanel card(LayoutManager lm) {
        JPanel p = new JPanel(lm);
        p.setBackground(CARD);
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE, 1, true), new EmptyBorder(12, 14, 12, 14)));
        return p;
    }
    /** Μικρή ετικέτα-σήμα (π.χ. διαθεσιμότητα, κατάσταση). */
    public static JLabel chip(String text, Color fg, Color bg) {
        JLabel l = new JLabel(text);
        l.setOpaque(true);
        l.setForeground(fg);
        l.setBackground(bg);
        l.setFont(l.getFont().deriveFont(13f));
        l.setBorder(new EmptyBorder(2, 8, 2, 8));
        return l;
    }
    public static JLabel label(String text, float size, int style, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(style, size));
        l.setForeground(color);
        return l;
    }
    /** Κύριο κουμπί ενέργειας (έντονο, χρώμα εταιρείας). */
    public static JButton primary(String text, Runnable action) {
        JButton b = button(text, action);
        b.setFont(b.getFont().deriveFont(Font.BOLD));
        b.setForeground(Color.WHITE);
        b.setBackground(ACCENT);
        b.putClientProperty("Nimbus.Overrides", primaryDefaults());
        return b;
    }
    private static UIDefaults primaryDefaults() {
        UIDefaults d = new UIDefaults();
        d.put("Button.background", ACCENT);
        d.put("Button.textForeground", Color.WHITE);
        d.put("Button[Enabled].textForeground", Color.WHITE);
        return d;
    }
    /** Κάθετη λίστα από κάρτες μέσα σε scroll, που απλώνονται σε όλο το πλάτος. */
    public static class Stack extends JPanel implements Scrollable {
        public Stack() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(PAGE);
            setBorder(new EmptyBorder(8, 8, 8, 8));
        }
        public void addCard(JComponent c) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
            add(c);
            add(Box.createVerticalStrut(8));
        }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 24; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 40; }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }
    public static JScrollPane scroll(JComponent c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(PAGE);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        return sp;
    }

    public static JTable table(Model m) {
        JTable t = new JTable(m);
        t.setRowHeight(26);
        t.setAutoCreateRowSorter(true);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setFillsViewportHeight(true);
        return t;
    }

    /** Απλό μοντέλο πίνακα: στήλες + γραμμές + το αντικείμενο κάθε γραμμής (για επιλογή). */
    public static class Model extends AbstractTableModel {
        private final String[] cols;
        private final List<Object[]> rows = new ArrayList<>();
        private final List<Object> refs = new ArrayList<>();
        public Model(String... cols) { this.cols = cols; }
        public void clear() { rows.clear(); refs.clear(); fireTableDataChanged(); }
        public void add(Object ref, Object... values) { rows.add(values); refs.add(ref); }
        public void done() { fireTableDataChanged(); }
        public Object ref(JTable t) {
            int v = t.getSelectedRow();
            return v < 0 ? null : refs.get(t.convertRowIndexToModel(v));
        }
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Object getValueAt(int r, int c) { return rows.get(r)[c]; }
        @Override public Class<?> getColumnClass(int c) {
            for (Object[] r : rows) if (r[c] != null) return r[c] instanceof Number ? r[c].getClass() : r[c] instanceof Boolean ? Boolean.class : String.class;
            return String.class;
        }
    }
}
