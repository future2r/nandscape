package name.ulbricht.nandscape.view;

import java.util.Optional;

import name.ulbricht.nandscape.Messages;

/// The values of the About dialog: the version of the application and of the platform it runs on. It needs no
/// running JavaFX.
public final class AboutViewModel {

    private final String version;
    private final String javaVersion;
    private final String javaFxVersion;
    private final String operatingSystem;

    /// Creates the content for the running application; called by the FXML loader.
    public AboutViewModel() {
        this(Optional.ofNullable(AboutViewModel.class.getModule().getDescriptor())
                        .flatMap(descriptor -> descriptor.rawVersion()),
                Runtime.version().toString(),
                Optional.ofNullable(System.getProperty("javafx.runtime.version")).orElse("?"),
                System.getProperty("os.name") + " " + System.getProperty("os.version") + " ("
                        + System.getProperty("os.arch") + ")");
    }

    /// Creates the content from given values, for tests.
    ///
    /// @param moduleVersion   the version of the application module, empty for a development build
    /// @param javaVersion     the version of the Java runtime
    /// @param javaFxVersion   the version of JavaFX
    /// @param operatingSystem name, version and architecture of the operating system
    AboutViewModel(final Optional<String> moduleVersion, final String javaVersion, final String javaFxVersion,
            final String operatingSystem) {
        this.version = moduleVersion.filter(v -> !v.isBlank())
                .map(v -> Messages.format("about.version", v))
                .orElse(Messages.format("about.developmentVersion"));
        this.javaVersion = javaVersion;
        this.javaFxVersion = javaFxVersion;
        this.operatingSystem = operatingSystem;
    }

    /// Returns the version line.
    ///
    /// @return `Version x.y.z`, or a note that this is a development build
    public String getVersion() {
        return this.version;
    }

    /// Returns the version of the Java runtime.
    ///
    /// @return the version
    public String getJavaVersion() {
        return this.javaVersion;
    }

    /// Returns the version of JavaFX.
    ///
    /// @return the version
    public String getJavaFxVersion() {
        return this.javaFxVersion;
    }

    /// Returns the operating system.
    ///
    /// @return name, version and architecture
    public String getOperatingSystem() {
        return this.operatingSystem;
    }
}
