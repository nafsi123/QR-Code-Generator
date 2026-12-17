import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;

public class QRCodeGeneratorApp extends JFrame {
    private static final Color BG = new Color(32, 34, 40);
    private static final Color FIELD = new Color(48, 51, 60);
    private static final Color FG = new Color(235, 235, 240);
    private static final Color ACCENT = new Color(0, 140, 230);

    private final JComboBox<String> typeBox = new JComboBox<>(new String[]{"Text", "URL"});
    private final JTextArea input = new JTextArea(5, 24);
    private final JSpinner sizeSpinner = new JSpinner(new SpinnerNumberModel(400, 200, 2000, 50));
    private final JCheckBox padding = new JCheckBox("Allow Padding", true);
    private final JLabel preview = new JLabel("QR ekhane dekhabe", SwingConstants.CENTER);
    private final DefaultListModel<HistoryStore.Entry> historyModel = new DefaultListModel<>();
    private final JList<HistoryStore.Entry> historyList = new JList<>(historyModel);
    private final HistoryStore store = new HistoryStore();
    private BufferedImage currentImage;

    public QRCodeGeneratorApp() {
        super("QRCoder - Easy QR Code Generator");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(14, 14));
        root.setBackground(BG);
        root.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));

        preview.setPreferredSize(new Dimension(360, 360));
        preview.setOpaque(true);
        preview.setBackground(FIELD);
        preview.setForeground(FG);
        root.add(preview, BorderLayout.CENTER);
        root.add(buildControls(), BorderLayout.EAST);
        root.add(buildHistory(), BorderLayout.SOUTH);

        setContentPane(root);
        pack();
        setMinimumSize(getSize());
        setLocationRelativeTo(null);

        for (HistoryStore.Entry e : store.load()) historyModel.addElement(e);
    }

    private JPanel buildControls() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(BG);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 0, 4, 0);

        input.setLineWrap(true);
        input.setBackground(FIELD);
        input.setForeground(FG);
        input.setCaretColor(FG);
        padding.setBackground(BG);
        padding.setForeground(FG);

        JButton generate = button("Generate QR");
        JButton save = button("Save as PNG");
        generate.addActionListener(e -> generate(true));
        save.addActionListener(e -> savePng());

        panel.add(label("Type"), c);
        panel.add(typeBox, c);
        panel.add(label("Text / URL"), c);
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        panel.add(new JScrollPane(input), c);
        c.weighty = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        panel.add(label("Image size (px)"), c);
        panel.add(sizeSpinner, c);
        panel.add(padding, c);
        panel.add(generate, c);
        panel.add(save, c);
        return panel;
    }

    private JPanel buildHistory() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBackground(BG);
        historyList.setBackground(FIELD);
        historyList.setForeground(FG);
        historyList.setVisibleRowCount(6);
        historyList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        historyList.addListSelectionListener(e -> {
            HistoryStore.Entry entry = historyList.getSelectedValue();
            if (e.getValueIsAdjusting() || entry == null) return;
            typeBox.setSelectedItem(entry.type);
            input.setText(entry.text);
            generate(false);
        });

        JButton clear = button("Clear History");
        clear.addActionListener(e -> {
            int ok = JOptionPane.showConfirmDialog(this, "Shob history muche felben?",
                    "Confirm", JOptionPane.YES_NO_OPTION);
            if (ok == JOptionPane.YES_OPTION) {
                historyModel.clear();
                saveHistory();
            }
        });

        panel.add(label("History (click korle abar dekhabe)"), BorderLayout.NORTH);
        panel.add(new JScrollPane(historyList), BorderLayout.CENTER);
        panel.add(clear, BorderLayout.SOUTH);
        return panel;
    }

    private JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(FG);
        return l;
    }

    private JButton button(String text) {
        JButton b = new JButton(text);
        b.setBackground(ACCENT);
        b.setForeground(Color.WHITE);
        b.setOpaque(true);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        return b;
    }

    /** UI theke QR banay. addToHistory false hole shudhu preview. */
    private boolean generate(boolean addToHistory) {
        String text = input.getText();
        String type = (String) typeBox.getSelectedItem();
        if (text.trim().isEmpty()) {
            error("Age kichu likhun.");
            return false;
        }
        if ("URL".equals(type)) {
            text = text.trim();
            if (!text.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) text = "https://" + text;
            if (text.matches(".*\\s.*")) {
                error("URL e space thaka jabe na.");
                return false;
            }
            input.setText(text);
        }
        try {
            boolean[][] modules = QrEncoder.encode(text);
            int size = (Integer) sizeSpinner.getValue();
            currentImage = render(modules, size, padding.isSelected() ? 4 : 0);
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
            return false;
        }
        preview.setText(null);
        preview.setIcon(new ImageIcon(currentImage.getScaledInstance(340, 340, Image.SCALE_REPLICATE)));

        if (addToHistory) {
            historyModel.add(0, HistoryStore.newEntry(type, text));
            if (historyModel.size() > 100) historyModel.removeElementAt(100);
            saveHistory();
        }
        return true;
    }

    /** Protiti module purno pixel e aaka, jate scan porishkar hoy. */
    private static BufferedImage render(boolean[][] m, int size, int border) {
        int total = m.length + border * 2;
        int scale = Math.max(1, size / total);
        // padding off thakle image QR er thik soman hobe
        int imageSize = border == 0 ? m.length * scale : Math.max(size, total * scale);
        int offset = (imageSize - m.length * scale) / 2;

        BufferedImage img = new BufferedImage(imageSize, imageSize, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, imageSize, imageSize);
        g.setColor(Color.BLACK);
        for (int y = 0; y < m.length; y++)
            for (int x = 0; x < m.length; x++)
                if (m[y][x]) g.fillRect(offset + x * scale, offset + y * scale, scale, scale);
        g.dispose();
        return img;
    }

    private void savePng() {
        // input bodlaleo jeno purono QR save na hoy
        if (!generate(false)) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("PNG image", "png"));
        chooser.setSelectedFile(new File("qrcode.png"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File file = chooser.getSelectedFile();
        if (!file.getName().toLowerCase().endsWith(".png")) file = new File(file.getPath() + ".png");
        if (file.exists() && JOptionPane.showConfirmDialog(this, "File ache, replace korben?",
                "Confirm", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            ImageIO.write(currentImage, "png", file);
            JOptionPane.showMessageDialog(this, "Save hoyeche:\n" + file.getAbsolutePath());
        } catch (IOException ex) {
            error("Save hoyni: " + ex.getMessage());
        }
    }

    private void saveHistory() {
        List<HistoryStore.Entry> entries = java.util.Collections.list(historyModel.elements());
        try {
            store.save(entries);
        } catch (IOException ex) {
            error("History save hoyni: " + ex.getMessage());
        }
    }

    private void error(String message) {
        JOptionPane.showMessageDialog(this, message, "Error", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new QRCodeGeneratorApp().setVisible(true));
    }
}
