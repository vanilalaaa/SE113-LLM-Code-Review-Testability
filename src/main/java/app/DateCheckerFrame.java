package app;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.FlowLayout;
import java.awt.Font;

/**
 * Minimal Swing GUI (Lab1: "test cases for graphic user interface to check layout").
 * Keeps zero business logic — it only reads the three fields and delegates to
 * {@link InputValidator}, so the GUI is a thin, replaceable shell.
 */
public class DateCheckerFrame extends JFrame {

    private final JTextField dayField = new JTextField(3);
    private final JTextField monthField = new JTextField(3);
    private final JTextField yearField = new JTextField(5);
    private final JLabel resultLabel = new JLabel("Enter a date and press Check");

    public DateCheckerFrame() {
        super("Date Checker — SE113 mini app");
        JPanel panel = new JPanel(new FlowLayout());
        panel.add(new JLabel("Day:"));
        panel.add(dayField);
        panel.add(new JLabel("Month:"));
        panel.add(monthField);
        panel.add(new JLabel("Year:"));
        panel.add(yearField);
        JButton checkButton = new JButton("Check");
        checkButton.setName("checkButton");
        panel.add(checkButton);
        resultLabel.setFont(resultLabel.getFont().deriveFont(Font.BOLD));
        add(panel, java.awt.BorderLayout.CENTER);
        add(resultLabel, java.awt.BorderLayout.SOUTH);

        checkButton.addActionListener(e -> onCheck());

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(520, 140);
        setLocationRelativeTo(null);
    }

    /** Handler extracted so it can be invoked directly from automated UI-ish tests. */
    void onCheck() {
        try {
            resultLabel.setText(
                InputValidator.validateDate(dayField.getText(), monthField.getText(), yearField.getText()));
        } catch (InputValidator.ValidationException ex) {
            resultLabel.setText("Error: " + ex.getMessage());
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new DateCheckerFrame().setVisible(true));
    }
}
