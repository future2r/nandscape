package name.ulbricht.nandscape.view;

import java.nio.file.Path;
import java.util.Optional;

/// The dialogs the view model needs. The view shows them as JavaFX windows; tests answer them in code.
public interface Dialogs {

    /// The answer to the question whether to save changes.
    enum Answer {

        /// Save the changes first.
        SAVE,

        /// Go on without saving.
        DISCARD,

        /// Do not go on.
        CANCEL
    }

    /// Lets the user choose a project file to open.
    ///
    /// @return the file, or empty if the user cancelled
    Optional<Path> chooseFileToOpen();

    /// Lets the user choose where to save a project.
    ///
    /// @param suggestedName the file name to suggest
    /// @return the file, or empty if the user cancelled
    Optional<Path> chooseFileToSave(String suggestedName);

    /// Asks whether to save the changes of a project before it is closed.
    ///
    /// @param name the name of the project
    /// @return the answer
    Answer askToSave(String name);

    /// Asks for the name of a new circuit.
    ///
    /// @param suggested the name the field starts with
    /// @return the entered name, or empty if the user cancelled or entered nothing
    Optional<String> askCircuitName(String suggested);

    /// Asks for the seed of the random values at power-up.
    ///
    /// @param current the seed the field starts with
    /// @return the entered seed, or empty if the user cancelled or entered no whole number
    Optional<Long> askSeed(long current);

    /// Shows an error.
    ///
    /// @param message the text for the user
    void showError(String message);
}
