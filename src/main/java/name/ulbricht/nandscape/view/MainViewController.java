package name.ulbricht.nandscape.view;

import java.io.IOException;
import java.util.Map;

import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Property;
import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.settings.WindowState;

/// Connects the controls of the main window with the [MainViewModel]: it only binds and forwards.
public final class MainViewController {

    @FXML
    private BorderPane rootPane;
    @FXML
    private MainViewModel viewModel;
    @FXML
    private RadioMenuItem systemMenuItem;
    @FXML
    private RadioMenuItem lightMenuItem;
    @FXML
    private RadioMenuItem darkMenuItem;
    @FXML
    private Label statusLabel;
    @FXML
    private Label simulationLabel;
    @FXML
    private StackPane board;
    @FXML
    private VBox palette;
    @FXML
    private ToggleButton runButton;

    @FXML
    private Menu recentMenu;
    @FXML
    private MenuItem undoMenuItem;
    @FXML
    private MenuItem redoMenuItem;
    @FXML
    private MenuItem cutMenuItem;
    @FXML
    private MenuItem copyMenuItem;
    @FXML
    private MenuItem deleteMenuItem;
    @FXML
    private Label propertiesHeading;
    @FXML
    private Label propertiesDetails;
    @FXML
    private VBox inputsRow;
    @FXML
    private TextField inputsField;
    @FXML
    private VBox delayRow;
    @FXML
    private TextField delayField;
    @FXML
    private VBox initialRow;
    @FXML
    private CheckBox initialCheck;
    @FXML
    private VBox frequencyRow;
    @FXML
    private TextField frequencyField;
    @FXML
    private VBox valueRow;
    @FXML
    private CheckBox valueCheck;
    @FXML
    private VBox colorRow;
    @FXML
    private ChoiceBox<String> colorChoice;
    @FXML
    private VBox nameRow;
    @FXML
    private TextField nameField;
    @FXML
    private VBox textRow;
    @FXML
    private TextField textField;

    private BoardView boardView;

    /// Creates the controller; called by the FXML loader.
    public MainViewController() {
        // the set-up happens in initialize()
    }

    @FXML
    private void initialize() {
        this.statusLabel.textProperty().bind(this.viewModel.statusProperty());
        initializeBoard();
        initializeEditing();
        initializeProperties();
        initializeAppearance();
        this.viewModel.setDialogs(new FxDialogs(() -> this.rootPane.getScene() == null ? null
                : this.rootPane.getScene().getWindow()));
        this.viewModel.setClipboard(new FxClipboard());
    }

    /// Returns the view model of the window.
    ///
    /// @return the view model
    public MainViewModel getViewModel() {
        return this.viewModel;
    }

    /// Takes over the stored settings.
    ///
    /// @param settings the settings
    public void applySettings(final Settings settings) {
        this.viewModel.applySettings(settings);
    }

    /// Returns the settings to store.
    ///
    /// @param window position and size of the main window
    /// @return the settings
    public Settings getSettings(final WindowState window) {
        return this.viewModel.getSettings(window);
    }

    @FXML
    private void handleExit() {
        if (this.viewModel.confirmClose()) {
            Platform.exit();
        }
    }

    @FXML
    private void handleAbout() throws IOException {
        AboutViewController.createDialog(this.rootPane.getScene().getWindow()).showAndWait();
    }

    @FXML
    private void handleNew() {
        this.viewModel.newProject();
        this.boardView.fit();
    }

    @FXML
    private void handleOpen() {
        this.viewModel.open();
        this.boardView.fit();
    }

    @FXML
    private void handleSave() {
        this.viewModel.save();
    }

    @FXML
    private void handleSaveAs() {
        this.viewModel.saveAs();
    }

    @FXML
    private void handleUndo() {
        this.viewModel.board().undo();
    }

    @FXML
    private void handleRedo() {
        this.viewModel.board().redo();
    }

    @FXML
    private void handleCut() {
        this.viewModel.cut();
    }

    @FXML
    private void handleCopy() {
        this.viewModel.copy();
    }

    @FXML
    private void handlePaste() {
        this.viewModel.paste();
    }

    @FXML
    private void handleDelete() {
        this.viewModel.board().deleteSelection();
    }

    @FXML
    private void handleSelectAll() {
        this.viewModel.board().selectAll();
    }

    @FXML
    private void handleFit() {
        this.boardView.fit();
    }

    @FXML
    private void handleRun() {
        this.viewModel.board().toggleRunning();
    }

    @FXML
    private void handleStep() {
        this.viewModel.board().step();
    }

    /// Returns the circuit board.
    ///
    /// @return the board view
    BoardView getBoardView() {
        return this.boardView;
    }

    private void initializeBoard() {
        final var model = this.viewModel.board();
        this.boardView = new BoardView(model);
        this.board.getChildren().add(this.boardView);
        this.simulationLabel.textProperty().bind(model.simulationStatusProperty());
        model.runningProperty().subscribe(this.runButton::setSelected);
        for (final var item : this.palette.lookupAll(".palette-item")) {
            item.setOnDragDetected(e -> {
                final var dragboard = item.startDragAndDrop(TransferMode.COPY);
                final var content = new ClipboardContent();
                content.putString(BoardView.DRAG_PREFIX + item.getUserData());
                dragboard.setContent(content);
                e.consume();
            });
        }
    }

    /// Asks whether to save unsaved changes before the window closes; the application calls this.
    ///
    /// @return `true` if the window may close
    public boolean confirmClose() {
        return this.viewModel.confirmClose();
    }

    private void initializeEditing() {
        final var model = this.viewModel.board();
        this.undoMenuItem.disableProperty().bind(model.canUndoProperty().not());
        this.redoMenuItem.disableProperty().bind(model.canRedoProperty().not());
        this.cutMenuItem.disableProperty().bind(model.hasSelectionProperty().not());
        this.copyMenuItem.disableProperty().bind(model.hasSelectionProperty().not());
        this.deleteMenuItem.disableProperty().bind(model.hasSelectionProperty().not());
        this.viewModel.getRecentFiles().subscribe(this::showRecentFiles);
    }

    private void showRecentFiles() {
        final var items = this.recentMenu.getItems();
        items.clear();
        for (final var file : this.viewModel.getRecentFiles()) {
            final var item = new MenuItem(file.getFileName().toString());
            item.setMnemonicParsing(false);
            item.setOnAction(_ -> {
                this.viewModel.openRecent(file);
                this.boardView.fit();
            });
            items.add(item);
        }
        this.recentMenu.setDisable(items.isEmpty());
    }

    private void initializeProperties() {
        final var properties = this.viewModel.board().properties();
        this.propertiesHeading.textProperty().bind(properties.headingProperty());
        this.propertiesDetails.textProperty().bind(properties.detailsProperty());
        this.propertiesDetails.visibleProperty().bind(properties.detailsProperty().isNotEmpty());
        this.propertiesDetails.managedProperty().bind(this.propertiesDetails.visibleProperty());
        final var rows = Map.of(Property.INPUTS, this.inputsRow, Property.DELAY, this.delayRow, Property.INITIAL,
                this.initialRow, Property.FREQUENCY, this.frequencyRow, Property.VALUE, this.valueRow,
                Property.COLOR, this.colorRow, Property.NAME, this.nameRow, Property.TEXT, this.textRow);
        rows.forEach((property, row) -> {
            row.visibleProperty().bind(properties.availableProperty(property));
            row.managedProperty().bind(row.visibleProperty());
        });
        Map.of(Property.INPUTS, this.inputsField, Property.DELAY, this.delayField, Property.FREQUENCY,
                this.frequencyField, Property.NAME, this.nameField, Property.TEXT, this.textField)
                .forEach((property, field) -> {
                    properties.valueProperty(property).subscribe(field::setText);
                    field.setOnAction(_ -> properties.commit(property, field.getText()));
                    field.focusedProperty().subscribe(focused -> {
                        if (!focused) {
                            properties.commit(property, field.getText());
                        }
                    });
                });
        Map.of(Property.INITIAL, this.initialCheck, Property.VALUE, this.valueCheck).forEach((property, check) -> {
            properties.valueProperty(property).subscribe(value -> check.setSelected("1".equals(value)));
            check.setOnAction(_ -> properties.commit(property, check.isSelected() ? "1" : "0"));
        });
        this.colorChoice.getItems().setAll(Property.COLORS);
        this.colorChoice.setConverter(new StringConverter<>() {
            @Override
            public String toString(final String color) {
                return color == null ? "" : Messages.format("properties.color." + color);
            }

            @Override
            public String fromString(final String text) {
                throw new UnsupportedOperationException();
            }
        });
        properties.valueProperty(Property.COLOR).subscribe(color ->
                this.colorChoice.setValue(color.isEmpty() ? null : color));
        this.colorChoice.setOnAction(_ -> {
            if (this.colorChoice.getValue() != null) {
                properties.commit(Property.COLOR, this.colorChoice.getValue());
            }
        });
    }

    private void initializeAppearance() {
        final var items = Map.of(Appearance.SYSTEM, this.systemMenuItem, Appearance.LIGHT, this.lightMenuItem,
                Appearance.DARK, this.darkMenuItem);
        items.forEach((appearance, item) ->
                item.setOnAction(_ -> this.viewModel.appearanceProperty().set(appearance)));
        this.viewModel.appearanceProperty().subscribe(appearance -> {
            items.get(appearance).setSelected(true);
            showAppearance();
        });
        this.rootPane.sceneProperty().subscribe(scene -> {
            if (scene != null) {
                // the style sheet belongs to the scene, so that the dialogs take it over
                scene.getStylesheets().add(MainView.getStylesheet());
                showAppearance();
            }
        });
    }

    private void showAppearance() {
        final var scene = this.rootPane.getScene();
        if (scene != null) {
            scene.getPreferences().setColorScheme(switch (this.viewModel.appearanceProperty().get()) {
                case SYSTEM -> null;
                case LIGHT -> ColorScheme.LIGHT;
                case DARK -> ColorScheme.DARK;
            });
        }
    }
}
