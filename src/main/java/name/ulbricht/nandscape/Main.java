package name.ulbricht.nandscape;

import javafx.application.Application;

/// Entry point.
public final class Main {

    private Main() {
    }

    /// Launches the JavaFX application.
    ///
    /// @param args command line arguments, passed on to JavaFX
    public static void main(final String[] args) {
        Application.launch(NandscapeApp.class, args);
    }
}
