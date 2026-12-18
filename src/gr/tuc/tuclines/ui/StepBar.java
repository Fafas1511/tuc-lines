package gr.tuc.tuclines.ui;

import javax.swing.*;
import java.awt.*;

/** Μπάρα βημάτων του οδηγού κράτησης: ολοκληρωμένα (✓), τρέχον (έντονο) και επόμενα βήματα. */
public class StepBar extends JComponent {
    private final String[] steps;
    private int current;

    public StepBar(String... steps) {
        this.steps = steps;
        setPreferredSize(new Dimension(800, 74));
        setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
    }
    public void setCurrent(int i) { current = i; repaint(); }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int n = steps.length, w = getWidth(), r = 14, cy = 24;
        int seg = w / n;
        for (int i = 0; i < n; i++) {
            int cx = seg * i + seg / 2;
            if (i < n - 1) {
                g.setColor(i < current ? Ui.OK : Ui.LINE);
                g.setStroke(new BasicStroke(3));
                g.drawLine(cx + r + 4, cy, cx + seg - r - 4, cy);
            }
            boolean done = i < current, now = i == current;
            g.setColor(done ? Ui.OK : now ? Ui.ACCENT : Color.WHITE);
            g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
            g.setColor(done ? Ui.OK : now ? Ui.ACCENT : Ui.LINE);
            g.setStroke(new BasicStroke(2));
            g.drawOval(cx - r, cy - r, 2 * r, 2 * r);
            String mark = done ? "✓" : String.valueOf(i + 1);
            g.setFont(getFont().deriveFont(Font.BOLD, 15f));
            g.setColor(done || now ? Color.WHITE : Ui.MUTED);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(mark, cx - fm.stringWidth(mark) / 2, cy + fm.getAscent() / 2 - 2);
            g.setFont(getFont().deriveFont(now ? Font.BOLD : Font.PLAIN, 14f));
            g.setColor(now ? Ui.ACCENT : done ? Color.DARK_GRAY : Ui.MUTED);
            fm = g.getFontMetrics();
            g.drawString(steps[i], cx - fm.stringWidth(steps[i]) / 2, cy + r + 22);
        }
        g.dispose();
    }
}
