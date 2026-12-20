package name.ulbricht.nandscape.view;

import java.util.Optional;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleObjectProperty;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.settings.WindowState;

/// The state and the commands of the main window. It needs no running JavaFX, so tests use it directly.
public final class MainViewModel {

    private final ReadOnlyStringWrapper title =
            new ReadOnlyStringWrapper(this, "title", Messages.format("application.title"));
    private final ReadOnlyStringWrapper status =
            new ReadOnlyStringWrapper(this, "status", Messages.format("status.ready"));
    private final ObjectProperty<Appearance> appearance =
            new SimpleObjectProperty<>(this, "appearance", Appearance.SYSTEM);

    /// Creates the view model of an empty window; called by the FXML loader.
    public MainViewModel() {
        // all values start with their defaults
    }

    /// The title of the window.
    ///
    /// @return the observable title
    public ReadOnlyStringProperty titleProperty() {
        return this.title.getReadOnlyProperty();
    }

    /// The text of the status bar.
    ///
    /// @return the observable text
    public ReadOnlyStringProperty statusProperty() {
        return this.status.getReadOnlyProperty();
    }

    /// The color scheme of the window.
    ///
    /// @return the property
    public ObjectProperty<Appearance> appearanceProperty() {
        return this.appearance;
    }

    /// Takes over the stored settings.
    ///
    /// @param settings the settings
    public void applySettings(final Settings settings) {
        this.appearance.set(settings.appearance());
    }

    /// Returns the settings to store.
    ///
    /// @param window position and size of the main window
    /// @return the settings
    public Settings getSettings(final WindowState window) {
        return new Settings(Optional.of(window), this.appearance.get());
    }
}
