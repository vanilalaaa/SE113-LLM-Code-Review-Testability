package app;

/**
 * Entry point. With three arguments it runs headless (useful for demos / CI /
 * automation); with none it launches the GUI.
 *
 * <pre>
 *   java app.Main 29 2 2024   -&gt;  29/02/2024 is a VALID date
 *   java app.Main 29 2 2023   -&gt;  29/2/2023 is an INVALID date
 *   java app.Main             -&gt;  opens the Swing window
 * </pre>
 */
public class Main {
    public static void main(String[] args) {
        if (args.length == 3) {
            try {
                System.out.println(InputValidator.validateDate(args[0], args[1], args[2]));
            } catch (InputValidator.ValidationException ex) {
                System.out.println("Invalid input: " + ex.getMessage());
            }
        } else {
            DateCheckerFrame.main(args);
        }
    }
}
