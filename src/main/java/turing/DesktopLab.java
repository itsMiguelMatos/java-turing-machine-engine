package turing;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.IOException;
import java.nio.file.Path;
import static turing.Engine.*;

/** Desktop debugger that drives the same engine used by the CLI. */
final class DesktopLab {
    private static final Color BG = new Color(15, 23, 35);
    private static final Color PANEL = new Color(24, 35, 51);
    private static final Color INK = new Color(230, 238, 248);
    private static final Color MUTED = new Color(157, 177, 199);
    private static final Color ACCENT = new Color(68, 215, 176);
    private static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 14);
    private final JFrame frame = new JFrame("Turing Engine | Architecture Lab");
    private final JComboBox<LabSession.Example> examples = new JComboBox<>(
            LabSession.EXAMPLES.toArray(LabSession.Example[]::new));
    private final JTextField input = new JTextField("1011", 16);
    private final JSpinner budget = new JSpinner(new SpinnerNumberModel(100, 1, LabSession.MAX_STEPS, 1));
    private final JSlider speed = new JSlider(1, 20, 4);
    private final JLabel summary = label("", 18, INK);
    private final JLabel filename = label("", 12, MUTED);
    private final JLabel notice = label("Select an experiment, then step or run.", 13, MUTED);
    private final JPanel tapes = new JPanel();
    private final JTextArea log = new JTextArea(9, 60);
    private final JComboBox<String> choices = new JComboBox<>();
    private final JButton play = button("Run");
    private final JButton pause = button("Pause");
    private final JButton next = button("Step");
    private final JButton back = button("Undo");
    private final JButton reset = button("Reset / load");
    private final JButton search = button("Search (BFS)");
    private final JButton compare = button("Compare CPU");
    private final JButton open = button("Open .tm");
    private final Timer timer = new Timer(250, event -> advance(true));
    private LabSession session;
    private Path path = LabSession.EXAMPLES.getFirst().path();
    private boolean busy;

    static void launch() {
        SwingUtilities.invokeLater(() -> new DesktopLab().show());
    }
    private DesktopLab() {
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(850, 650));
        frame.setSize(1120, 820);
        frame.setLocationRelativeTo(null);
        JPanel root = new JPanel(new BorderLayout(14, 14));
        root.setBackground(BG);
        root.setBorder(new EmptyBorder(22, 24, 22, 24));
        JPanel header = vertical(BG);
        header.add(label("TURING ENGINE", 13, ACCENT));
        header.add(label("Architecture Lab", 31, INK));
        header.add(label("Inspect finite rules, tape memory and execution paths.", 14, MUTED));
        root.add(header, BorderLayout.NORTH);

        JPanel center = vertical(PANEL);
        center.setBorder(new EmptyBorder(16, 16, 16, 16));
        JPanel config = row();
        config.add(label("Experiment", 13, MUTED)); config.add(examples); config.add(open);
        center.add(config);
        config = row();
        config.add(label("Input", 13, MUTED)); config.add(input);
        config.add(label("Budget", 13, MUTED)); config.add(budget); config.add(reset);
        center.add(config); center.add(filename);
        center.add(Box.createVerticalStrut(10));
        center.add(summary);
        JPanel controls = row();
        controls.add(play); controls.add(pause); controls.add(next); controls.add(back);
        controls.add(label("Steps/sec", 13, MUTED)); speed.setPreferredSize(new Dimension(115, 32));
        speed.setOpaque(false); controls.add(speed);
        controls.add(label("Rule", 13, MUTED)); choices.setPrototypeDisplayValue("1: next | [0] | [R]"); controls.add(choices);
        center.add(controls);
        tapes.setLayout(new BoxLayout(tapes, BoxLayout.Y_AXIS)); tapes.setBackground(PANEL);
        JScrollPane tapeScroll = new JScrollPane(tapes);
        tapeScroll.setPreferredSize(new Dimension(950, 245));
        tapeScroll.setBorder(BorderFactory.createLineBorder(new Color(46, 63, 83)));
        center.add(tapeScroll); center.add(Box.createVerticalStrut(8));
        JPanel analysis = row(); analysis.add(search); analysis.add(compare); center.add(analysis);
        center.add(notice);
        root.add(center, BorderLayout.CENTER);

        JPanel output = vertical(PANEL);
        output.setBorder(new EmptyBorder(10, 12, 12, 12));
        output.add(label("Execution journal", 16, INK));
        log.setEditable(false); log.setBackground(BG); log.setForeground(INK);
        log.setFont(MONO); log.setLineWrap(true); log.setWrapStyleWord(true);
        output.add(new JScrollPane(log));
        root.add(output, BorderLayout.SOUTH);
        frame.setContentPane(root);
        examples.addActionListener(e -> {
            var example = (LabSession.Example) examples.getSelectedItem();
            if (example != null) { path = example.path(); input.setText(example.input()); load(); }
        });
        open.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser("examples");
            chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Turing definition (*.tm)", "tm"));
            if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
                path = chooser.getSelectedFile().toPath(); load();
            }
        });
        reset.addActionListener(e -> load());
        next.addActionListener(e -> advance(false));
        back.addActionListener(e -> {
            timer.stop();
            if (session != null && session.machine.undo()) append("UNDO -> " + session.machine.state() + " / step " + session.machine.steps());
            refresh();
        });
        play.addActionListener(e -> {
            if (session != null && session.canStep()) {
                timer.setDelay(1000 / speed.getValue()); timer.start(); refresh();
            }
        });
        pause.addActionListener(e -> { timer.stop(); refresh(); });
        speed.addChangeListener(e -> timer.setDelay(1000 / speed.getValue()));
        search.addActionListener(e -> analyze(false));
        compare.addActionListener(e -> analyze(true));
        load();
    }
    private void show() { frame.setVisible(true); }
    private void load() {
        timer.stop(); session = null; log.setText("");
        filename.setText(path.toString());
        try {
            budget.commitEdit();
            session = new LabSession(LabSession.load(path), input.getText(), (Integer) budget.getValue());
            append("Loaded " + path.getFileName() + " | " + session.definition.tapes() + " tape(s) | budget " + session.budget);
            notice.setText("Input and budget changes apply on Reset / load.");
        } catch (IOException | IllegalArgumentException | java.text.ParseException e) {
            append("ERROR: " + e.getMessage()); notice.setText("Unable to load definition.");
        }
        refresh();
    }
    private void advance(boolean automatic) {
        if (session == null || !session.canStep()) { timer.stop(); refresh(); return; }
        try {
            if (automatic && session.machine.choices().size() > 1) {
                timer.stop(); notice.setText("Branch point: choose a rule and Step, or use Search (BFS).");
            } else {
                session.step(Math.max(0, choices.getSelectedIndex()));
                session.machine.lastTransition().ifPresent(t -> append("%d  %s -> %s | read %s | write %s | move %s"
                        .formatted(t.step(), t.from(), t.to(), t.read(), t.write(), t.moves())));
                if (!session.canStep()) { timer.stop(); append("STOP: " + session.status()); }
            }
        } catch (RuntimeException e) { timer.stop(); append("ERROR: " + e.getMessage()); }
        refresh();
    }
    private void analyze(boolean cpu) {
        if (session == null || busy) return;
        timer.stop(); busy = true;
        var target = session;
        notice.setText(cpu ? "Comparing increment models..." : "Searching from the initial configuration (bounded)...");
        refresh();
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() {
                if (cpu) {
                    var r = ModelComparison.increment(target.definition, target.input, target.budget);
                    return "Turing: " + r.turingStatus() + ", " + r.turingSteps() + " transitions, output " + r.turingOutput()
                            + "\nStored-program CPU: " + r.storedStatus() + ", " + r.instructions() + " instructions, output " + r.storedOutput()
                            + "\nExpected numeric value: " + r.expected() + " | Equivalent: " + r.equivalent()
                            + "\nCounts are model-specific, not a speed benchmark.";
                }
                var r = target.search();
                return "BFS: " + r.status() + " / " + r.reason() + " | expanded " + r.expanded()
                        + " | discovered " + r.discovered() + " | peak frontier " + r.peakFrontier()
                        + " | attempted transitions " + r.transitionsExamined() + "\nRule path: " + r.path();
            }
            @Override protected void done() {
                try { append(get()); notice.setText("Analysis complete. The debug cursor is unchanged."); }
                catch (Exception e) { append("ERROR: " + (e.getCause() == null ? e.getMessage() : e.getCause().getMessage())); notice.setText("Analysis failed."); }
                finally { busy = false; refresh(); }
            }
        }.execute();
    }
    private void refresh() {
        boolean ready = session != null && !busy;
        boolean running = timer.isRunning();
        examples.setEnabled(!busy); input.setEnabled(!busy); budget.setEnabled(!busy);
        reset.setEnabled(!busy); open.setEnabled(!busy);
        play.setEnabled(ready && session.canStep() && !running);
        pause.setEnabled(running); next.setEnabled(ready && session.canStep() && !running);
        back.setEnabled(ready && session.canUndo() && !running);
        search.setEnabled(ready && !running);
        compare.setEnabled(ready && !running && path.getFileName().toString().equals("increment.tm"));
        choices.removeAllItems(); tapes.removeAll();
        if (session == null) { summary.setText("No definition loaded"); }
        else {
            summary.setText(session.machine.state() + "   |   " + session.status() + "   |   Step " + session.machine.steps() + " / " + session.budget
                    + "   |   Undo " + session.machine.undoDepth());
            int i = 0;
            for (var rule : session.machine.choices()) choices.addItem((i++) + ": " + rule.next() + " | " + rule.write() + " | " + rule.moves());
            for (int t = 0; t < session.definition.tapes(); t++) {
                var v = session.tape(t);
                tapes.add(label("Tape " + t + "   |   Head " + v.head() + "   |   Occupied " + v.occupied(), 13, MUTED));
                JPanel cells = new JPanel(new GridLayout(1, LabSession.WINDOW, 3, 0));
                cells.setBackground(PANEL);
                for (int c = 0; c < v.symbols().length(); c++) {
                    long address = v.start() + c;
                    JPanel cell = vertical(address == v.head() ? ACCENT : BG);
                    cell.setBorder(new EmptyBorder(6, 2, 6, 2));
                    JLabel pos = new JLabel(Long.toString(address), SwingConstants.CENTER);
                    pos.setForeground(address == v.head() ? BG : MUTED);
                    pos.setAlignmentX(Component.CENTER_ALIGNMENT);
                    JLabel symbol = new JLabel(String.valueOf(v.symbols().charAt(c)), SwingConstants.CENTER);
                    symbol.setFont(MONO.deriveFont(Font.BOLD, 22)); symbol.setForeground(address == v.head() ? BG : INK);
                    symbol.setAlignmentX(Component.CENTER_ALIGNMENT);
                    cell.add(pos); cell.add(symbol); cells.add(cell);
                }
                tapes.add(cells); tapes.add(Box.createVerticalStrut(9));
            }
        }
        choices.setEnabled(ready && !running && choices.getItemCount() > 1);
        tapes.revalidate(); tapes.repaint();
    }
    private void append(String line) {
        log.append(line + "\n");
        if (log.getDocument().getLength() > 65_536) log.replaceRange("", 0, log.getDocument().getLength() - 49_152);
        log.setCaretPosition(log.getDocument().getLength());
    }
    private static JButton button(String text) {
        JButton b = new JButton(text); b.setBackground(new Color(225, 235, 242)); b.setForeground(BG);
        b.setFocusPainted(false); return b;
    }
    private static JPanel row() { JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 5)); p.setOpaque(false); return p; }
    private static JPanel vertical(Color color) { JPanel p = new JPanel(); p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS)); p.setBackground(color); return p; }
    private static JLabel label(String text, int size, Color color) { JLabel l = new JLabel(text); l.setForeground(color); l.setFont(l.getFont().deriveFont((float)size)); return l; }
}
