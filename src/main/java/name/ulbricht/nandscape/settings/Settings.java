package name.ulbricht.nandscape.settings;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/// The values the application remembers between two starts.
///
/// @param window      position and size of the main window, or empty before the first start
/// @param appearance  the color scheme
/// @param recentFiles the files opened or saved last, the most recent first
public record Settings(Optional<WindowState> window, Appearance appearance, List<Path> recentFiles) {

    /// How many recent files are remembered.
    public static final int MAX_RECENT_FILES = 8;

    /// The values of the first start.
    public static final Settings DEFAULTS = new Settings(Optional.empty(), Appearance.SYSTEM, List.of());

    /// Copies the list of recent files and limits it to [#MAX_RECENT_FILES].
    public Settings {
        recentFiles = List.copyOf(recentFiles.subList(0, Math.min(recentFiles.size(), MAX_RECENT_FILES)));
    }
}
