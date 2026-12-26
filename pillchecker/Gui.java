package pillchecker;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import pillchecker.cache.LocalCache;
import pillchecker.cache.MedicationList;
import pillchecker.client.OpenFdaClient;
import pillchecker.client.RxNormClient;
import pillchecker.model.InteractionAlert;
import pillchecker.service.InteractionChecker;

public class Gui {

    private enum AppearanceMode {
        SYSTEM,
        LIGHT,
        DARK;

        static AppearanceMode fromConfig(String raw) {
            if (raw == null) {
                return SYSTEM;
            }
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "LIGHT" -> LIGHT;
                case "DARK" -> DARK;
                default -> SYSTEM;
            };
        }
    }

    private record Theme(
        boolean dark,
        Color windowBg,
        Color sidebarBg,
        Color cardBg,
        Color composerBg,
        Color border,
        Color ink,
        Color inkMuted,
        Color accent,
        Color accentInk,
        Color critBg,
        Color critFg,
        Color warnBg,
        Color warnFg
    ) {
        static Theme forMode(AppearanceMode mode) {
            boolean dark = switch (mode) {
                case DARK -> true;
                case LIGHT -> false;
                case SYSTEM -> detectSystemDark();
            };
            if (dark) {
                return new Theme(
                    true,
                    new Color(0x0F1115),
                    new Color(0x16191F),
                    new Color(0x1D2129),
                    new Color(0x252A34),
                    new Color(0x313744),
                    new Color(0xF5F7FA),
                    new Color(0x9AA3B2),
                    new Color(0x0A84FF),
                    new Color(0xFFFFFF),
                    new Color(0x3D1A20),
                    new Color(0xFF6961),
                    new Color(0x3B2C14),
                    new Color(0xFFD60A)
                );
            }
            return new Theme(
                false,
                new Color(0xF4F5F7),
                new Color(0xEAECEF),
                new Color(0xFFFFFF),
                new Color(0xFFFFFF),
                new Color(0xD8DCE3),
                new Color(0x18191C),
                new Color(0x666C78),
                new Color(0x007AFF),
                new Color(0xFFFFFF),
                new Color(0xFDECEC),
                new Color(0xC41E2A),
                new Color(0xFFF6E5),
                new Color(0x9A5B00)
            );
        }

        private static boolean detectSystemDark() {
            try {
                Process p = new ProcessBuilder(
                    "defaults",
                    "read",
                    "-g",
                    "AppleInterfaceStyle"
                ).start();
                return new String(p.getInputStream().readAllBytes())
                    .trim()
                    .equals("Dark");
            } catch (IOException e) {
                return false;
            }
        }
    }

    private static final Path PREFS_FILE = Path.of(
        System.getProperty("user.home"),
        ".pillchecker",
        "ui.properties"
    );

    private final Properties prefs = loadPrefs();
    private AppearanceMode appearanceMode = AppearanceMode.fromConfig(
        prefs.getProperty("appearance", "SYSTEM")
    );
    private Locale currentLocale = Locale.forLanguageTag(
        prefs.getProperty(
            "lang",
            Locale.getDefault().getLanguage().equals("tr") ? "tr" : "en"
        )
    );
    private String region = prefs.getProperty(
        "region",
        Locale.getDefault().getCountry()
    );
    private ResourceBundle bundle = loadBundle(currentLocale);
    private Theme theme = Theme.forMode(appearanceMode);

    private final MedicationList saved = new MedicationList();
    private final RxNormClient rxNorm = new RxNormClient();
    private final InteractionChecker checker = new InteractionChecker(
        new LocalCache(
            Path.of(System.getProperty("user.home"), ".pillchecker", "cache"),
            Duration.ofDays(7)
        ),
        new OpenFdaClient()
    );

    private JFrame frame;
    private JTextArea composerInput;
    private JPanel savedChips;
    private JPanel resultsStream;
    private JLabel headlineStatus;
    private JLabel telemetryLabel;
    private JToggleButton quotesToggle;
    private final List<JComponent> interactiveControls = new ArrayList<>();
    private List<InteractionAlert> lastAlerts = List.of();
    private boolean busy;

    public static void main(String[] args) {
        System.setProperty("apple.awt.application.name", "PillChecker");
        System.setProperty("apple.awt.application.appearance", "system");
        SwingUtilities.invokeLater(() -> new Gui().show());
    }

    private void show() {
        applyMacAppearanceProperty();
        if (frame == null) {
            frame = new JFrame("PillChecker");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setSize(1120, 740);
            frame.setMinimumSize(new Dimension(920, 600));
            frame.setLocationRelativeTo(null);
        }
        String typed = composerInput == null ? "" : composerInput.getText();
        boolean showQuotes = quotesToggle != null && quotesToggle.isSelected();

        interactiveControls.clear();
        composerInput = new JTextArea(2, 40);
        savedChips = new JPanel();
        resultsStream = new WidthPanel();
        headlineStatus = new JLabel(t("ready"));
        telemetryLabel = new JLabel(t("sources"));
        quotesToggle = new JToggleButton(t("quotes"));
        composerInput.setText(typed);
        quotesToggle.setSelected(showQuotes);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(theme.windowBg());
        root.add(buildSidebar(), BorderLayout.WEST);
        root.add(buildWorkspace(), BorderLayout.CENTER);

        frame.setContentPane(root);
        refreshSavedList();
        if (lastAlerts.isEmpty()) {
            showEmptyState(t("empty"));
        } else {
            renderAlerts();
        }
        frame.revalidate();
        frame.repaint();
        frame.setVisible(true);
    }

    private void applyMacAppearanceProperty() {
        String value = switch (appearanceMode) {
            case DARK -> "NSAppearanceNameDarkAqua";
            case LIGHT -> "NSAppearanceNameAqua";
            case SYSTEM -> "system";
        };
        System.setProperty("apple.awt.application.appearance", value);
    }

    private void setAppearance(AppearanceMode mode) {
        this.appearanceMode = mode;
        this.theme = Theme.forMode(mode);
        prefs.setProperty("appearance", mode.name());
        savePrefs();
        show();
    }

    private void setLanguage(String tag) {
        this.currentLocale = Locale.forLanguageTag(tag);
        this.bundle = loadBundle(currentLocale);
        prefs.setProperty("lang", tag);
        savePrefs();
        show();
    }

    private void setRegion(String code) {
        region = code;
        lastAlerts = List.of(); // old results used the other country's brands
        prefs.setProperty("region", code);
        savePrefs();
        show();
    }

    private JComponent buildRegionSegment() {
        List<String> codes = List.of("GB", "TR", "RU");
        int active = Math.max(0, codes.indexOf(region));
        System.setProperty("pill.region", codes.get(active));
        return segmentedBar(
            List.of("US & UK", "Türkiye", "Россия"),
            active,
            idx -> setRegion(codes.get(idx))
        );
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel(new BorderLayout(0, 14));
        sidebar.setPreferredSize(new Dimension(260, 0));
        sidebar.setBackground(theme.sidebarBg());
        sidebar.setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, theme.border()),
                new EmptyBorder(22, 16, 16, 16)
            )
        );

        JLabel appTitle = new JLabel("PillChecker");
        appTitle.setFont(font(20, Font.BOLD));
        appTitle.setForeground(theme.ink());

        JLabel appSub = new JLabel(t("subtitle"));
        appSub.setFont(font(12, Font.PLAIN));
        appSub.setForeground(theme.inkMuted());

        JPanel brand = new JPanel(new GridLayout(2, 1, 0, 2));
        brand.setOpaque(false);
        brand.add(appTitle);
        brand.add(appSub);

        JLabel section = new JLabel(t("saved.title"));
        section.setFont(font(11, Font.BOLD));
        section.setForeground(theme.inkMuted());
        section.setBorder(new EmptyBorder(6, 2, 6, 2));

        savedChips.setLayout(new BoxLayout(savedChips, BoxLayout.Y_AXIS));
        savedChips.setOpaque(false);

        JPanel listHolder = new JPanel(new BorderLayout());
        listHolder.setOpaque(false);
        listHolder.add(section, BorderLayout.NORTH);
        listHolder.add(savedChips, BorderLayout.CENTER);

        JScrollPane scroll = new JScrollPane(listHolder);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);

        JLabel disclaimer = new JLabel(
            "<html><body style='width:160px'>" +
                t("disclaimer") +
                "</body></html>"
        );
        disclaimer.setFont(font(11, Font.PLAIN));
        disclaimer.setForeground(theme.inkMuted());

        sidebar.add(brand, BorderLayout.NORTH);
        sidebar.add(scroll, BorderLayout.CENTER);
        sidebar.add(disclaimer, BorderLayout.SOUTH);
        return sidebar;
    }

    private JPanel buildWorkspace() {
        JPanel stage = new JPanel(new BorderLayout(0, 14));
        stage.setBackground(theme.windowBg());
        stage.setBorder(new EmptyBorder(20, 24, 20, 24));

        JPanel header = new JPanel(new BorderLayout(0, 10));
        header.setOpaque(false);

        JPanel statusCol = new JPanel(new GridLayout(2, 1, 0, 2));
        statusCol.setOpaque(false);
        headlineStatus.setFont(font(16, Font.BOLD));
        headlineStatus.setForeground(theme.ink());
        telemetryLabel.setFont(font(12, Font.PLAIN));
        telemetryLabel.setForeground(theme.inkMuted());
        statusCol.add(headlineStatus);
        statusCol.add(telemetryLabel);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controls.setOpaque(false);
        controls.add(buildLanguageSegment());
        controls.add(buildRegionSegment());

        quotesToggle.setFont(font(12, Font.BOLD));
        quotesToggle.setFocusPainted(false);
        quotesToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        quotesToggle.setMargin(new Insets(6, 12, 6, 12));
        quotesToggle.addActionListener(e -> renderAlerts());
        interactiveControls.add(quotesToggle);

        header.add(statusCol, BorderLayout.WEST);
        JPanel secondRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        secondRow.setOpaque(false);
        secondRow.add(buildAppearanceSegment());
        secondRow.add(quotesToggle);

        JPanel rows = new JPanel(new GridLayout(2, 1, 0, 6));
        rows.setOpaque(false);
        rows.add(controls);
        rows.add(secondRow);
        header.add(rows, BorderLayout.SOUTH);

        resultsStream.setLayout(new BoxLayout(resultsStream, BoxLayout.Y_AXIS));
        resultsStream.setOpaque(false);

        JScrollPane scroll = new JScrollPane(resultsStream);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        stage.add(header, BorderLayout.NORTH);
        stage.add(scroll, BorderLayout.CENTER);
        stage.add(buildComposer(), BorderLayout.SOUTH);
        return stage;
    }

    private JComponent buildLanguageSegment() {
        List<String> tags = List.of("en", "tr", "ru");
        return segmentedBar(
            List.of("EN", "TR", "RU"),
            Math.max(0, tags.indexOf(currentLocale.getLanguage())),
            idx -> setLanguage(tags.get(idx))
        );
    }

    private JComponent buildAppearanceSegment() {
        int active = switch (appearanceMode) {
            case SYSTEM -> 0;
            case LIGHT -> 1;
            case DARK -> 2;
        };
        return segmentedBar(
            List.of(t("theme.system"), t("theme.light"), t("theme.dark")),
            active,
            idx ->
                setAppearance(
                    idx == 1
                        ? AppearanceMode.LIGHT
                        : idx == 2
                          ? AppearanceMode.DARK
                          : AppearanceMode.SYSTEM
                )
        );
    }

    private JComponent segmentedBar(
        List<String> labels,
        int selectedIdx,
        java.util.function.IntConsumer onSelect
    ) {
        SurfaceCard bar = new SurfaceCard(
            14,
            theme.sidebarBg(),
            theme.border(),
            false
        );
        bar.setLayout(new FlowLayout(FlowLayout.LEFT, 2, 2));
        for (int i = 0; i < labels.size(); i++) {
            final int index = i;
            boolean active = i == selectedIdx;
            JButton seg = new JButton(labels.get(i)) {
                @Override
                protected void paintComponent(Graphics g) {
                    if (active) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(
                            RenderingHints.KEY_ANTIALIASING,
                            RenderingHints.VALUE_ANTIALIAS_ON
                        );
                        g2.setColor(theme.cardBg());
                        g2.fill(
                            new RoundRectangle2D.Float(
                                0.5f,
                                0.5f,
                                getWidth() - 1f,
                                getHeight() - 1f,
                                11,
                                11
                            )
                        );
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };
            seg.setContentAreaFilled(false);
            seg.setBorderPainted(false);
            seg.setFocusPainted(false);
            seg.setOpaque(false);
            seg.setFont(font(11, active ? Font.BOLD : Font.PLAIN));
            seg.setForeground(active ? theme.ink() : theme.inkMuted());
            seg.setMargin(new Insets(4, 9, 4, 9));
            seg.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            seg.addActionListener(e -> onSelect.accept(index));
            interactiveControls.add(seg);
            bar.add(seg);
        }
        return bar;
    }

    private JComponent buildComposer() {
        SurfaceCard composer = new SurfaceCard(
            20,
            theme.composerBg(),
            theme.border(),
            true
        );
        composer.setLayout(new BorderLayout(0, 10));
        composer.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        JLabel label = new JLabel(t("input.title"));
        label.setFont(font(11, Font.BOLD));
        label.setForeground(theme.inkMuted());
        JLabel hint = new JLabel(t("input.hint"));
        hint.setFont(font(11, Font.PLAIN));
        hint.setForeground(theme.inkMuted());
        topRow.add(label, BorderLayout.WEST);
        topRow.add(hint, BorderLayout.EAST);

        composerInput.setOpaque(false);
        composerInput.setLineWrap(true);
        composerInput.setWrapStyleWord(true);
        composerInput.setForeground(theme.ink());
        composerInput.setCaretColor(theme.accent());
        composerInput.setBorder(new EmptyBorder(4, 2, 4, 2));
        composerInput.setFont(font(15, Font.PLAIN));
        configureComposerKeys();

        JScrollPane inputScroll = new JScrollPane(composerInput) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (
                    composerInput.getText().isEmpty() &&
                    !composerInput.hasFocus()
                ) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(
                        RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON
                    );
                    g2.setColor(theme.inkMuted());
                    g2.setFont(font(14, Font.PLAIN));
                    g2.drawString(t("placeholder"), 8, 22);
                    g2.dispose();
                }
            }
        };
        inputScroll.setPreferredSize(new Dimension(0, 74));
        inputScroll.setMinimumSize(new Dimension(0, 68));
        inputScroll.setBorder(
            BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(theme.border(), 1, true),
                new EmptyBorder(2, 4, 2, 4)
            )
        );
        inputScroll.setOpaque(false);
        inputScroll.getViewport().setOpaque(false);

        composerInput.addFocusListener(
            new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    inputScroll.repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    inputScroll.repaint();
                }
            }
        );
        composerInput.getDocument().addDocumentListener(
            new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    inputScroll.repaint();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    inputScroll.repaint();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    inputScroll.repaint();
                }
            }
        );

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.setOpaque(false);
        actions.add(pillButton(t("check.together"), true, this::checkTogether));
        actions.add(
            pillButton(t("check.saved"), false, this::checkAgainstSaved)
        );
        actions.add(pillButton(t("add"), false, () -> mutateList(true)));
        actions.add(pillButton(t("clear"), false, this::clearComposer));

        composer.add(topRow, BorderLayout.NORTH);
        composer.add(inputScroll, BorderLayout.CENTER);
        composer.add(actions, BorderLayout.SOUTH);
        return composer;
    }

    private void configureComposerKeys() {
        var inputMap = composerInput.getInputMap(JComponent.WHEN_FOCUSED);
        var actionMap = composerInput.getActionMap();
        inputMap.put(
            KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0),
            "submit-together"
        );
        inputMap.put(
            KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK),
            "insert-break"
        );
        actionMap.put(
            "submit-together",
            new AbstractAction() {
                @Override
                public void actionPerformed(java.awt.event.ActionEvent e) {
                    if (!busy) {
                        checkTogether();
                    }
                }
            }
        );
    }

    private void clearComposer() {
        composerInput.setText("");
        composerInput.requestFocusInWindow();
    }

    private JButton pillButton(String label, boolean primary, Runnable action) {
        JButton btn = new JButton(label) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON
                );
                boolean pressed =
                    getModel().isArmed() && getModel().isPressed();
                boolean hover = getModel().isRollover();

                Color fill;
                if (!isEnabled()) {
                    fill = theme.border();
                } else if (primary) {
                    fill = pressed
                        ? blend(theme.accent(), Color.BLACK, 0.18f)
                        : hover
                          ? blend(theme.accent(), Color.WHITE, 0.12f)
                          : theme.accent();
                } else {
                    Color base = theme.cardBg();
                    fill = pressed
                        ? blend(base, theme.ink(), 0.14f)
                        : hover
                          ? blend(base, theme.ink(), 0.07f)
                          : base;
                }

                float inset = pressed ? 1.5f : 0.5f;
                Shape pill = new RoundRectangle2D.Float(
                    inset,
                    inset,
                    getWidth() - inset * 2f,
                    getHeight() - inset * 2f,
                    16,
                    16
                );
                g2.setColor(fill);
                g2.fill(pill);
                if (!primary) {
                    g2.setColor(theme.border());
                    g2.setStroke(new BasicStroke(1f));
                    g2.draw(pill);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setOpaque(false);
        btn.setFont(font(13, Font.BOLD));
        btn.setForeground(primary ? theme.accentInk() : theme.ink());
        btn.setMargin(new Insets(8, 16, 8, 16));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(e -> action.run());
        interactiveControls.add(btn);
        return btn;
    }

    private List<String> parsedNames() {
        return Arrays.stream(composerInput.getText().split("[,\\n]"))
            .map(String::trim)
            .filter(s -> !s.isBlank())
            .toList();
    }

    private void mutateList(boolean add) {
        List<String> names = parsedNames();
        if (names.isEmpty()) {
            return;
        }
        names.forEach(add ? saved::add : saved::remove);
        composerInput.setText("");
        refreshSavedList();
        headlineStatus.setText(add ? t("added") : t("removed"));
    }

    private void refreshSavedList() {
        savedChips.removeAll();
        List<String> meds = saved.all();
        if (meds.isEmpty()) {
            JLabel empty = new JLabel(t("saved.empty"));
            empty.setFont(font(12, Font.PLAIN));
            empty.setForeground(theme.inkMuted());
            empty.setBorder(new EmptyBorder(4, 2, 0, 0));
            savedChips.add(empty);
        } else {
            for (String med : meds) {
                SurfaceCard chip = new SurfaceCard(
                    12,
                    theme.cardBg(),
                    theme.border(),
                    false
                );
                chip.setLayout(new BorderLayout(8, 0));
                chip.setBorder(new EmptyBorder(7, 11, 7, 10));

                JLabel name = new JLabel(med);
                name.setFont(font(13, Font.PLAIN));
                name.setForeground(theme.ink());

                JLabel remove = new JLabel("×");
                remove.setFont(font(14, Font.BOLD));
                remove.setForeground(theme.inkMuted());
                remove.setCursor(
                    Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                );
                remove.addMouseListener(
                    new MouseAdapter() {
                        @Override
                        public void mouseClicked(MouseEvent e) {
                            saved.remove(med);
                            refreshSavedList();
                        }
                    }
                );

                chip.add(name, BorderLayout.CENTER);
                chip.add(remove, BorderLayout.EAST);
                savedChips.add(chip);
                savedChips.add(Box.createVerticalStrut(6));
            }
        }
        savedChips.revalidate();
        savedChips.repaint();
    }

    private void checkTogether() {
        List<String> names = parsedNames();
        if (names.size() < 2) {
            showEmptyState(t("need.two"));
            return;
        }
        runBackground(t("checking"), () ->
            checker.checkRegimen(
                names.stream().map(rxNorm::toIngredient).toList()
            )
        );
    }

    private void checkAgainstSaved() {
        List<String> names = parsedNames();
        List<String> meds = saved.all();
        if (names.size() != 1 || meds.isEmpty()) {
            showEmptyState(t("need.saved"));
            return;
        }
        runBackground(t("checking"), () -> {
            String candidate = rxNorm.toIngredient(names.get(0));
            return meds
                .stream()
                .map(existing ->
                    checker.checkPair(candidate, rxNorm.toIngredient(existing))
                )
                .toList();
        });
    }

    private void runBackground(
        String label,
        Supplier<List<InteractionAlert>> task
    ) {
        busy = true;
        interactiveControls.forEach(c -> c.setEnabled(false));
        headlineStatus.setText(label);
        telemetryLabel.setText(t("loading"));
        showEmptyState(t("wait"));

        new SwingWorker<List<InteractionAlert>, Void>() {
            @Override
            protected List<InteractionAlert> doInBackground() {
                return task.get();
            }

            @Override
            protected void done() {
                busy = false;
                interactiveControls.forEach(c -> c.setEnabled(true));
                try {
                    lastAlerts = get();
                    renderAlerts();
                } catch (InterruptedException | ExecutionException ex) {
                    lastAlerts = List.of();
                    headlineStatus.setText(t("failed"));
                    telemetryLabel.setText(t("unverified"));
                    showEmptyState(t("error") + ex.getMessage());
                }
            }
        }.execute();
    }

    private void showEmptyState(String message) {
        lastAlerts = List.of();
        resultsStream.removeAll();
        JLabel label = new JLabel(
            "<html><body style='width:500px;text-align:center;'>" +
                message +
                "</body></html>",
            SwingConstants.CENTER
        );
        label.setFont(font(14, Font.PLAIN));
        label.setForeground(theme.inkMuted());
        label.setAlignmentX(Component.CENTER_ALIGNMENT);
        resultsStream.add(Box.createVerticalGlue());
        resultsStream.add(label);
        resultsStream.add(Box.createVerticalGlue());
        resultsStream.revalidate();
        resultsStream.repaint();
    }

    private void renderAlerts() {
        if (lastAlerts.isEmpty()) {
            return;
        }
        resultsStream.removeAll();

        long unresolved = lastAlerts
            .stream()
            .filter(InteractionAlert::isUnresolved)
            .count();
        long highOrCritical = lastAlerts
            .stream()
            .filter(a -> !a.isUnresolved() && a.getSeverity().getRank() >= 3)
            .count();

        headlineStatus.setText(lastAlerts.size() + t("evaluated"));
        telemetryLabel.setText(
            highOrCritical + t("high") + unresolved + t("unresolved")
        );

        if (unresolved > 0) {
            SurfaceCard banner = new SurfaceCard(
                14,
                theme.warnBg(),
                theme.border(),
                false
            );
            banner.setLayout(new BorderLayout());
            banner.setBorder(new EmptyBorder(10, 14, 10, 14));
            JLabel text = new JLabel(unresolved + t("banner"));
            text.setFont(font(13, Font.BOLD));
            text.setForeground(theme.warnFg());
            banner.add(text, BorderLayout.CENTER);
            resultsStream.add(banner);
            resultsStream.add(Box.createVerticalStrut(12));
        }

        lastAlerts
            .stream()
            .sorted(Comparator.comparingInt(Gui::priority).reversed())
            .forEach(alert -> {
                resultsStream.add(buildAlertCard(alert));
                resultsStream.add(Box.createVerticalStrut(10));
            });

        resultsStream.revalidate();
        resultsStream.repaint();
    }

    private JPanel buildAlertCard(InteractionAlert alert) {
        int rank = alert.getSeverity().getRank();
        boolean unresolved = alert.isUnresolved();

        String badgeLabel = unresolved
            ? t("level.UNRESOLVED")
            : rank == 0
              ? t("level.NONE")
              : t("level." + alert.getSeverity().name());
        Color badgeBg = unresolved
            ? theme.warnBg()
            : rank >= 3
              ? theme.critBg()
              : rank >= 1
                ? theme.warnBg()
                : theme.windowBg();
        Color badgeFg = unresolved
            ? theme.warnFg()
            : rank >= 3
              ? theme.critFg()
              : rank >= 1
                ? theme.warnFg()
                : theme.inkMuted();

        SurfaceCard card = new SurfaceCard(
            16,
            theme.cardBg(),
            theme.border(),
            false
        );
        card.setLayout(new BorderLayout(0, 8));
        card.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel head = new JPanel(new BorderLayout(8, 0));
        head.setOpaque(false);
        JLabel pair = new JLabel(alert.getDrugA() + "  +  " + alert.getDrugB());
        pair.setFont(font(15, Font.BOLD));
        pair.setForeground(theme.ink());

        SurfaceCard pill = new SurfaceCard(10, badgeBg, badgeBg, false);
        pill.setLayout(new FlowLayout(FlowLayout.CENTER, 8, 2));
        JLabel badge = new JLabel(badgeLabel);
        badge.setFont(font(11, Font.BOLD));
        badge.setForeground(badgeFg);
        pill.add(badge);

        head.add(pair, BorderLayout.WEST);
        head.add(pill, BorderLayout.EAST);

        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        body.add(
            copyBlock(
                t("status." + alert.getSeverity().name()),
                13,
                theme.ink()
            )
        );

        String summary = alert.getSummary();
        if (quotesToggle.isSelected() || unresolved) {
            body.add(Box.createVerticalStrut(6));
            body.add(copyBlock(summary, 12, theme.inkMuted()));
            body.add(Box.createVerticalStrut(4));
            JLabel source = new JLabel(t("source") + alert.getEvidenceSource());
            source.setFont(font(11, Font.PLAIN));
            source.setForeground(theme.inkMuted());
            body.add(source);
        } else if (
            summary.startsWith("Known risk:") ||
            summary.startsWith("Both contain")
        ) {
            body.add(Box.createVerticalStrut(4));
            body.add(
                copyBlock(
                    summary.lines().findFirst().orElse(""),
                    12,
                    theme.inkMuted()
                )
            );
        }

        card.add(head, BorderLayout.NORTH);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private JTextArea copyBlock(String text, int size, Color color) {
        JTextArea area = new JTextArea(text);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setOpaque(false);
        area.setBorder(null);
        area.setFont(font(size, Font.PLAIN));
        area.setForeground(color);
        return area;
    }

    private String t(String key) {
        try {
            return bundle.getString(key);
        } catch (MissingResourceException e) {
            return key;
        }
    }

    private static ResourceBundle loadBundle(Locale locale) {
        return ResourceBundle.getBundle(
            "pillchecker.messages",
            locale,
            ResourceBundle.Control.getNoFallbackControl(
                ResourceBundle.Control.FORMAT_PROPERTIES
            )
        );
    }

    private static Properties loadPrefs() {
        Properties props = new Properties();
        if (Files.isRegularFile(PREFS_FILE)) {
            try (InputStream in = Files.newInputStream(PREFS_FILE)) {
                props.load(in);
            } catch (IOException ignored) {}
        }
        return props;
    }

    private void savePrefs() {
        try {
            Files.createDirectories(PREFS_FILE.getParent());
            try (OutputStream out = Files.newOutputStream(PREFS_FILE)) {
                prefs.store(out, "PillChecker UI preferences");
            }
        } catch (IOException ignored) {}
    }

    private static int priority(InteractionAlert alert) {
        return alert.isUnresolved() ? 25 : alert.getSeverity().getRank() * 10;
    }

    private static Font font(int size, int style) {
        return new Font(Font.SANS_SERIF, style, size);
    }

    private static Color blend(Color a, Color b, float ratio) {
        float inv = 1f - ratio;
        return new Color(
            Math.min(255, Math.round(a.getRed() * inv + b.getRed() * ratio)),
            Math.min(
                255,
                Math.round(a.getGreen() * inv + b.getGreen() * ratio)
            ),
            Math.min(255, Math.round(a.getBlue() * inv + b.getBlue() * ratio))
        );
    }

    private static final class WidthPanel extends JPanel implements Scrollable {

        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 16;
        }

        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return r.height;
        }

        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        public boolean getScrollableTracksViewportHeight() {
            Component parent = getParent();
            return (
                parent != null && parent.getHeight() > getPreferredSize().height
            );
        }
    }

    private static final class SurfaceCard extends JPanel {

        private final int radius;
        private final Color fill;
        private final Color border;
        private final boolean elevated;

        SurfaceCard(int radius, Color fill, Color border, boolean elevated) {
            this.radius = radius;
            this.fill = fill;
            this.border = border;
            this.elevated = elevated;
            setOpaque(false);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(
                RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON
            );
            int pad = elevated ? 2 : 0;
            Shape shape = new RoundRectangle2D.Float(
                pad + 0.5f,
                pad + 0.5f,
                getWidth() - pad * 2 - 1f,
                getHeight() - pad * 2 - 1f,
                radius,
                radius
            );
            if (elevated) {
                g2.setColor(new Color(0, 0, 0, 32));
                g2.fill(
                    new RoundRectangle2D.Float(
                        pad + 0.5f,
                        pad + 3f,
                        getWidth() - pad * 2 - 1f,
                        getHeight() - pad * 2 - 1f,
                        radius,
                        radius
                    )
                );
            }
            g2.setColor(fill);
            g2.fill(shape);
            if (border != null && !border.equals(fill)) {
                g2.setColor(border);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(shape);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
