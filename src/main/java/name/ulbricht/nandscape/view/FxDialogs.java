package name.ulbricht.nandscape.view;

import java.io.File;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Supplier;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.TextInputDialog;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import name.ulbricht.nandscape.Messages;

/// The [Dialogs] as JavaFX windows in front of the main window.
final class FxDialogs implements Dialogs {

    private final Supplier<Window> owner;
    private Optional<Path> lastDirectory = Optional.empty();

    /// Creates the dialogs.
    ///
    /// @param owner the main window, once it exists
    FxDialogs(final Supplier<Window> owner) {
        this.owner = owner;
    }

    @Override
    public Optional<Path> chooseFileToOpen() {
        final var chooser = chooser();
        chooser.setTitle(Messages.format("dialog.open.title"));
        return remember(Optional.ofNullable(chooser.showOpenDialog(this.owner.get())).map(f -> f.toPath()));
    }

    @Override
    public Optional<Path> chooseFileToSave(final String suggestedName) {
        final var chooser = chooser();
        chooser.setTitle(Messages.format("dialog.save.title"));
        chooser.setInitialFileName(suggestedName);
        return remember(Optional.ofNullable(chooser.showSaveDialog(this.owner.get())).map(f -> f.toPath()));
    }

    @Override
    public Answer askToSave(final String name) {
        final var save = new ButtonType(Messages.format("dialog.unsaved.save"), ButtonBar.ButtonData.YES);
        final var discard = new ButtonType(Messages.format("dialog.unsaved.discard"), ButtonBar.ButtonData.NO);
        final var alert = new Alert(Alert.AlertType.CONFIRMATION, Messages.format("dialog.unsaved.text", name), save,
                discard, ButtonType.CANCEL);
        alert.initOwner(this.owner.get());
        alert.setTitle(Messages.format("application.title"));
        alert.setHeaderText(Messages.format("dialog.unsaved.header"));
        final var answer = alert.showAndWait();
        if (answer.isEmpty() || answer.get() == ButtonType.CANCEL) {
            return Answer.CANCEL;
        }
        return answer.get() == save ? Answer.SAVE : Answer.DISCARD;
    }

    @Override
    public Optional<String> askCircuitName(final String suggested) {
        final var dialog = new TextInputDialog(suggested);
        dialog.initOwner(this.owner.get());
        dialog.setTitle(Messages.format("application.title"));
        dialog.setHeaderText(Messages.format("dialog.circuitName.header"));
        dialog.setContentText(Messages.format("dialog.circuitName.label"));
        return dialog.showAndWait().map(String::strip).filter(name -> !name.isEmpty());
    }

    @Override
    public Optional<Long> askSeed(final long current) {
        final var dialog = new TextInputDialog(Long.toString(current));
        dialog.initOwner(this.owner.get());
        dialog.setTitle(Messages.format("application.title"));
        dialog.setHeaderText(Messages.format("dialog.seed.header"));
        dialog.setContentText(Messages.format("dialog.seed.label"));
        return dialog.showAndWait().map(String::strip).flatMap(text -> {
            try {
                return Optional.of(Long.parseLong(text));
            } catch (NumberFormatException _) {
                return Optional.empty();
            }
        });
    }

    @Override
    public void showError(final String message) {
        final var alert = new Alert(Alert.AlertType.ERROR, message);
        alert.initOwner(this.owner.get());
        alert.setTitle(Messages.format("application.title"));
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    private FileChooser chooser() {
        final var chooser = new FileChooser();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(Messages.format("dialog.filter"),
                "*." + MainViewModel.EXTENSION));
        this.lastDirectory.map(Path::toFile).filter(File::isDirectory).ifPresent(chooser::setInitialDirectory);
        return chooser;
    }

    private Optional<Path> remember(final Optional<Path> chosen) {
        chosen.map(Path::getParent).ifPresent(directory -> this.lastDirectory = Optional.of(directory));
        return chosen;
    }
}
