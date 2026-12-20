package name.ulbricht.nandscape.settings;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/// The values the application remembers between two starts.
///
/// @param window           position and size of the main window, or empty before the first start
/// @param appearance       the color scheme
/// @param recentFiles      the files opened or saved last, the most recent first
/// @param analyzerCapacity the number of changes the logic analyzer keeps per probe, one of [#ANALYZER_CAPACITIES]
public record Settings(Optional<WindowState> window, Appearance appearance, List<Path> recentFiles,
        int analyzerCapacity) {

    /// How many recent files are remembered.
    public static final int MAX_RECENT_FILES = 8;

    /// The numbers of changes per probe the logic analyzer can keep.
    public static final List<Integer> ANALYZER_CAPACITIES = List.of(1_000, 10_000, 100_000);

    /// The number of changes per probe the logic analyzer keeps at first.
    public static final int DEFAULT_ANALYZER_CAPACITY = 10_000;

    /// The values of the first start.
    public static final Settings DEFAULTS = new Settings(Optional.empty(), Appearance.SYSTEM, List.of(),
            DEFAULT_ANALYZER_CAPACITY);

    /// Copies the list of recent files and limits it to [#MAX_RECENT_FILES]; an unknown capacity becomes
    /// [#DEFAULT_ANALYZER_CAPACITY].
    public Settings {
        recentFiles = List.copyOf(recentFiles.subList(0, Math.min(recentFiles.size(), MAX_RECENT_FILES)));
        if (!ANALYZER_CAPACITIES.contains(analyzerCapacity)) {
            analyzerCapacity = DEFAULT_ANALYZER_CAPACITY;
        }
    }
}
