package name.ulbricht.nandscape.view;

import java.util.Map;

import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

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

    private BoardView boardView;

    /// Creates the controller; called by the FXML loader.
    public MainViewController() {
        // the set-up happens in initialize()
    }

    @FXML
    private void initialize() {
        this.statusLabel.textProperty().bind(this.viewModel.statusProperty());
        initializeBoard();
        initializeAppearance();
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
        Platform.exit();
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
