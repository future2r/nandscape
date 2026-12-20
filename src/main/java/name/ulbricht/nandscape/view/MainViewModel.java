package name.ulbricht.nandscape.view;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.LongSupplier;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Fragment;
import name.ulbricht.nandscape.io.FormatException;
import name.ulbricht.nandscape.io.ProjectReader;
import name.ulbricht.nandscape.io.ProjectWriter;
import name.ulbricht.nandscape.library.Examples;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.settings.WindowState;

/// The state and the commands of the main window: the project file, the clipboard and the settings, with the
/// circuit board in a [BoardViewModel]. It needs no running JavaFX, so tests use it directly; dialogs and the
/// clipboard are interfaces that tests replace.
public final class MainViewModel {

    /// The file extension of projects, without the dot.
    public static final String EXTENSION = "nandscape";

    private final ReadOnlyStringWrapper title = new ReadOnlyStringWrapper(this, "title");
    private final ReadOnlyBooleanWrapper dirty = new ReadOnlyBooleanWrapper(this, "dirty");
    private final ObjectProperty<Appearance> appearance =
            new SimpleObjectProperty<>(this, "appearance", Appearance.SYSTEM);
    private final ObservableList<Path> recentFiles = FXCollections.observableArrayList();
    private final BoardViewModel board;
    private final HierarchyViewModel hierarchy;

    private Dialogs dialogs = new Dialogs() {
        @Override
        public Optional<Path> chooseFileToOpen() {
            return Optional.empty();
        }

        @Override
        public Optional<Path> chooseFileToSave(final String suggestedName) {
            return Optional.empty();
        }

        @Override
        public Answer askToSave(final String name) {
            return Answer.CANCEL;
        }

        @Override
        public Optional<String> askCircuitName(final String suggested) {
            return Optional.empty();
        }

        @Override
        public Optional<Long> askSeed(final long current) {
            return Optional.empty();
        }

        @Override
        public void showError(final String message) {
            // nobody to tell
        }
    };
    private TextClipboard clipboard = TextClipboard.inMemory();

    private Optional<Path> file = Optional.empty();
    private Project savedProject;
    private Project checkedProject;

    /// Creates the view model of an empty window; called by the FXML loader.
    public MainViewModel() {
        this(System::nanoTime);
    }

    /// Creates the view model with a clock for the simulation, for tests.
    ///
    /// @param clock the wall-clock time in nanoseconds
    MainViewModel(final LongSupplier clock) {
        this.board = new BoardViewModel(clock);
        this.hierarchy = new HierarchyViewModel(this.board);
        this.savedProject = this.board.project();
        this.board.revisionProperty().subscribe(this::updateTitle);
        updateTitle();
    }

    // ---- observable state ----

    /// The title of the window: the name of the project, with a star if it has unsaved changes.
    ///
    /// @return the observable title
    public ReadOnlyStringProperty titleProperty() {
        return this.title.getReadOnlyProperty();
    }

    /// Whether the project has changes that are not saved.
    ///
    /// @return the observable flag
    public ReadOnlyBooleanProperty dirtyProperty() {
        return this.dirty.getReadOnlyProperty();
    }

    /// The hint in the status bar.
    ///
    /// @return the observable text
    public ReadOnlyStringProperty statusProperty() {
        return this.board.hintProperty();
    }

    /// The color scheme of the window.
    ///
    /// @return the property
    public ObjectProperty<Appearance> appearanceProperty() {
        return this.appearance;
    }

    /// The files opened or saved last, the most recent first.
    ///
    /// @return the observable list; the view only reads it
    public ObservableList<Path> getRecentFiles() {
        return this.recentFiles;
    }

    /// Returns the circuit board with the simulation.
    ///
    /// @return the view model of the board
    public BoardViewModel board() {
        return this.board;
    }

    /// Returns the navigation through the hierarchy.
    ///
    /// @return the view model of the tabs, the tree and the breadcrumbs
    public HierarchyViewModel hierarchy() {
        return this.hierarchy;
    }

    /// Returns the file of the project.
    ///
    /// @return the file, or empty for a project that was never saved
    public Optional<Path> file() {
        return this.file;
    }

    /// Sets how the view model asks the user.
    ///
    /// @param newDialogs the dialogs
    public void setDialogs(final Dialogs newDialogs) {
        this.dialogs = newDialogs;
    }

    /// Sets the clipboard.
    ///
    /// @param newClipboard the clipboard
    public void setClipboard(final TextClipboard newClipboard) {
        this.clipboard = newClipboard;
    }

    // ---- files ----

    // ---- circuits ----

    /// Asks for a name, adds an empty circuit with it and opens it in a tab.
    public void newCircuit() {
        this.dialogs.askCircuitName(Messages.format("circuit.defaultName")).ifPresent(name ->
                this.hierarchy.open(Location.withoutInstance(this.board.newCircuit(name))));
    }

    /// Asks for a name and moves the selection into a new circuit of that name.
    public void extractSelection() {
        this.dialogs.askCircuitName(Messages.format("circuit.defaultName")).ifPresent(this.board::extractSelection);
    }

    /// Asks for a seed and restarts the simulation with it.
    public void askSeed() {
        this.dialogs.askSeed(this.board.seedProperty().get()).ifPresent(this.board::setSeed);
    }

    /// Opens the selected instance in a tab of its own.
    public void openSelection() {
        this.board.openSelection();
    }

    /// Starts an empty project (Ctrl+N), after asking whether to save the changes.
    public void newProject() {
        if (confirmClose()) {
            this.board.setProject(BoardViewModel.emptyProject());
            this.file = Optional.empty();
            this.savedProject = this.board.project();
            this.checkedProject = null;
            updateTitle();
        }
    }

    /// Opens an example as a new, untitled project, after asking whether to save the changes.
    ///
    /// @param id the id of the example, one of [Examples#IDS]
    public void openExample(final String id) {
        if (confirmClose()) {
            this.board.setProject(Examples.load(id, Messages.format("example." + id)));
            this.file = Optional.empty();
            this.savedProject = this.board.project();
            this.checkedProject = null;
            updateTitle();
        }
    }

    /// Lets the user choose a project and opens it (Ctrl+O), after asking whether to save the changes.
    public void open() {
        if (confirmClose()) {
            this.dialogs.chooseFileToOpen().ifPresent(this::load);
        }
    }

    /// Opens a recent project, after asking whether to save the changes.
    ///
    /// @param path the file
    public void openRecent(final Path path) {
        if (confirmClose()) {
            load(path);
        }
    }

    /// Saves the project into its file (Ctrl+S); a project without a file is saved as with [#saveAs()].
    ///
    /// @return `true` if saved
    public boolean save() {
        return this.file.isPresent() ? write(this.file.get()) : saveAs();
    }

    /// Lets the user choose a file and saves the project into it (Ctrl+Shift+S).
    ///
    /// @return `true` if saved
    public boolean saveAs() {
        final var chosen = this.dialogs.chooseFileToSave(name() + "." + EXTENSION);
        if (chosen.isEmpty()) {
            return false;
        }
        var path = chosen.get();
        if (!path.getFileName().toString().endsWith("." + EXTENSION)) {
            path = path.resolveSibling(path.getFileName() + "." + EXTENSION);
        }
        return write(path);
    }

    /// Asks whether to save unsaved changes before the project is closed.
    ///
    /// @return `true` if the project may be closed: it has no changes, they were saved, or the user discards them
    public boolean confirmClose() {
        if (!this.dirty.get()) {
            return true;
        }
        return switch (this.dialogs.askToSave(name())) {
            case SAVE -> save();
            case DISCARD -> true;
            case CANCEL -> false;
        };
    }

    // ---- clipboard ----

    /// Copies the selection to the clipboard (Ctrl+C).
    public void copy() {
        final var fragment = this.board.copySelection();
        if (fragment.isEmpty()) {
            return;
        }
        final var output = new ByteArrayOutputStream();
        try {
            new ProjectWriter().write(new Project(Fragment.CIRCUIT_ID, List.of(fragment.toCircuit())), output);
        } catch (final IOException e) {
            throw new IllegalStateException("Writing to memory failed", e);
        }
        this.clipboard.setText(output.toString(StandardCharsets.UTF_8));
    }

    /// Copies the selection to the clipboard and deletes it (Ctrl+X).
    public void cut() {
        copy();
        this.board.deleteSelection();
    }

    /// Inserts the components from the clipboard (Ctrl+V). A text that is not a copied part of a circuit is
    /// ignored.
    public void paste() {
        final var text = this.clipboard.getText();
        if (text.isEmpty()) {
            return;
        }
        try {
            final var project = new ProjectReader().read(
                    new ByteArrayInputStream(text.get().getBytes(StandardCharsets.UTF_8)), false);
            project.circuit(Fragment.CIRCUIT_ID).ifPresent(circuit -> this.board.paste(Fragment.of(circuit)));
        } catch (FormatException | IOException _) {
            // not ours
        }
    }

    // ---- settings ----

    /// Takes over the stored settings.
    ///
    /// @param settings the settings
    public void applySettings(final Settings settings) {
        this.appearance.set(settings.appearance());
        this.recentFiles.setAll(settings.recentFiles());
        this.board.analyzer().capacityProperty().set(settings.analyzerCapacity());
    }

    /// Returns the settings to store.
    ///
    /// @param window position and size of the main window
    /// @return the settings
    public Settings getSettings(final WindowState window) {
        return new Settings(Optional.of(window), this.appearance.get(), List.copyOf(this.recentFiles),
                this.board.analyzer().capacityProperty().get());
    }

    // ---- helpers ----

    private void load(final Path path) {
        try (var input = Files.newInputStream(path)) {
            this.board.setProject(new ProjectReader().read(input));
            this.file = Optional.of(path);
            this.savedProject = this.board.project();
            this.checkedProject = null;
            remember(path);
            updateTitle();
        } catch (final FormatException e) {
            this.dialogs.showError(Messages.format("file.formatError", path.getFileName(), e.line(),
                    Messages.format("format." + e.problem().name(), e.arguments().toArray())));
        } catch (final IOException e) {
            this.recentFiles.remove(path);
            this.dialogs.showError(Messages.format("file.readError", path.getFileName(), e.getMessage()));
        }
    }

    private boolean write(final Path path) {
        final var project = this.board.project();
        try {
            writeSafely(project, path);
        } catch (final IOException e) {
            this.dialogs.showError(Messages.format("file.writeError", path.getFileName(), e.getMessage()));
            return false;
        }
        this.file = Optional.of(path);
        this.savedProject = project;
        this.checkedProject = null;
        remember(path);
        updateTitle();
        return true;
    }

    /// Writes into a new file next to the target first and then puts it in the target's place, so that a failed
    /// save leaves the file saved before as it was.
    private static void writeSafely(final Project project, final Path path) throws IOException {
        final var folder = path.toAbsolutePath().getParent();
        final var temporary = Files.createTempFile(folder, "." + path.getFileName(), ".tmp");
        try {
            try (var output = Files.newOutputStream(temporary)) {
                new ProjectWriter().write(project, output);
            }
            try {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException _) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void remember(final Path path) {
        final var files = new ArrayList<>(this.recentFiles);
        files.remove(path);
        files.addFirst(path);
        this.recentFiles.setAll(files.subList(0, Math.min(files.size(), Settings.MAX_RECENT_FILES)));
    }

    private String name() {
        if (this.file.isEmpty()) {
            return Messages.format("file.untitled");
        }
        final var fileName = this.file.get().getFileName().toString();
        return fileName.endsWith("." + EXTENSION)
                ? fileName.substring(0, fileName.length() - EXTENSION.length() - 1) : fileName;
    }

    private void updateTitle() {
        // every change makes a new project, so the whole model is compared only after a change
        final var project = this.board.project();
        if (project != this.checkedProject) {
            this.checkedProject = project;
            this.dirty.set(project != this.savedProject && !project.equals(this.savedProject));
        }
        this.title.set(Messages.format("application.windowTitle", name() + (this.dirty.get() ? "*" : ""),
                Messages.format("application.title")));
    }
}
