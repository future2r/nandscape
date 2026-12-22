package name.ulbricht.nandscape.view;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Property;
import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.settings.WindowState;
import name.ulbricht.nandscape.sim.Logic;
import name.ulbricht.nandscape.sim.Simulation;

/// Connects the controls of the main window with the [MainViewModel]: it only binds and forwards.
public final class MainViewController {

    /// The numbers of inputs a gate can have.
    private static final List<String> INPUT_COUNTS = List.of("2", "3", "4");
    private static final List<String> BIT_COUNTS = List.of("1", "2", "3", "4", "5", "6", "7", "8");

    @FXML
    private BorderPane rootPane;
    @FXML
    private MainViewModel viewModel;
    @FXML
    private RadioMenuItem systemMenuItem;
    @FXML
    private CheckMenuItem analyzerMenuItem;
    @FXML
    private VBox analyzerPanel;
    @FXML
    private ScrollPane analyzerScroll;
    @FXML
    private Button analyzerFollowButton;
    @FXML
    private ChoiceBox<String> triggerProbeChoice;
    @FXML
    private ChoiceBox<Logic> triggerValueChoice;
    @FXML
    private ToggleButton armButton;
    @FXML
    private ChoiceBox<Integer> capacityChoice;
    private AnalyzerView analyzerView;
    @FXML
    private RadioMenuItem lightMenuItem;
    @FXML
    private RadioMenuItem darkMenuItem;
    @FXML
    private Label statusLabel;
    @FXML
    private Label simulationLabel;
    @FXML
    private Button zoomButton;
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
    private ChoiceBox<String> inputsChoice;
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
    private VBox lampsRow;
    @FXML
    private TextField lampsField;
    @FXML
    private VBox groupRow;
    @FXML
    private TextField groupField;
    @FXML
    private VBox bitRow;
    @FXML
    private TextField bitField;
    @FXML
    private VBox textRow;
    @FXML
    private TextField textField;
    @FXML
    private VBox sizeRow;
    @FXML
    private ChoiceBox<String> sizeChoice;
    @FXML
    private VBox addressBitsRow;
    @FXML
    private ChoiceBox<String> addressBitsChoice;
    @FXML
    private VBox dataBitsRow;
    @FXML
    private ChoiceBox<String> dataBitsChoice;
    @FXML
    private VBox contentRow;
    @FXML
    private ChoiceBox<RomEditorViewModel.View> romViewChoice;
    @FXML
    private HBox romBaseBox;
    @FXML
    private ChoiceBox<Integer> romBaseChoice;
    @FXML
    private VBox romContentPane;
    @FXML
    private ToggleButton romHexButton;
    @FXML
    private ToggleButton romBinaryButton;
    @FXML
    private ChoiceBox<Long> speedChoice;
    @FXML
    private MenuItem seedMenuItem;
    @FXML
    private MenuItem extractMenuItem;
    @FXML
    private MenuItem openInTabMenuItem;
    @FXML
    private HBox breadcrumbs;
    @FXML
    private TreeView<HierarchyViewModel.Node> hierarchyTree;
    @FXML
    private TitledPane projectCircuitsGroup;
    @FXML
    private VBox projectCircuitsPane;
    @FXML
    private TabPane circuitTabs;

    private BoardView boardView;
    /// Set while the tabs or the tree are filled from the view model, so that their selection is not sent back.
    private boolean updatingNavigation;

    /// Creates the controller; called by the FXML loader.
    public MainViewController() {
        // the set-up happens in initialize()
    }

    @FXML
    private void initialize() {
        this.statusLabel.textProperty().bind(this.viewModel.statusProperty());
        initializeBoard();
        initializeAnalyzer();
        initializeEditing();
        initializeHierarchy();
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
    private void handleNewCircuit() {
        this.viewModel.newCircuit();
    }

    @FXML
    private void handleExtract() {
        this.viewModel.extractSelection();
    }

    @FXML
    private void handleExample(final ActionEvent event) {
        if (event.getSource() instanceof final MenuItem item && item.getUserData() instanceof final String id) {
            this.viewModel.openExample(id);
            this.boardView.fit();
        }
    }

    @FXML
    private void handleCopyIntoProject() {
        this.viewModel.board().copyIntoProject();
    }

    @FXML
    private void handleOpenInTab() {
        this.viewModel.openSelection();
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
    private void handleZoomIn() {
        this.boardView.zoomIn();
    }

    @FXML
    private void handleZoomOut() {
        this.boardView.zoomOut();
    }

    @FXML
    private void handleActualSize() {
        this.boardView.actualSize();
    }

    @FXML
    private void handleAnalyzerZoomIn() {
        this.analyzerView.zoomIn();
    }

    @FXML
    private void handleAnalyzerZoomOut() {
        this.analyzerView.zoomOut();
    }

    @FXML
    private void handleAnalyzerFollow() {
        this.viewModel.board().analyzer().follow();
    }

    @FXML
    private void handleArm() {
        final var analyzer = this.viewModel.board().analyzer();
        if (analyzer.armedProperty().get()) {
            analyzer.disarm();
        } else {
            analyzer.arm();
        }
    }

    @FXML
    private void handleRun() {
        this.viewModel.board().toggleRunning();
    }

    @FXML
    private void handleStep() {
        this.viewModel.board().step();
    }

    @FXML
    private void handleSeed() {
        this.viewModel.askSeed();
    }

    @FXML
    private void handleRestart() {
        this.viewModel.board().restart();
    }

    /// Returns the circuit board.
    ///
    /// @return the board view
    BoardView getBoardView() {
        return this.boardView;
    }

    private void initializeAnalyzer() {
        final var analyzer = this.viewModel.board().analyzer();
        this.analyzerView = new AnalyzerView(analyzer);
        this.analyzerScroll.setContent(this.analyzerView);
        this.analyzerPanel.visibleProperty().bind(analyzer.visibleProperty());
        this.analyzerPanel.managedProperty().bind(this.analyzerPanel.visibleProperty());
        this.analyzerMenuItem.selectedProperty().bindBidirectional(analyzer.visibleProperty());
        this.analyzerFollowButton.disableProperty().bind(analyzer.followingProperty());
        this.triggerProbeChoice.setItems(analyzer.triggerChoices());
        this.triggerProbeChoice.valueProperty().bindBidirectional(analyzer.triggerProbeProperty());
        this.triggerValueChoice.getItems().setAll(Logic.ZERO, Logic.ONE);
        this.triggerValueChoice.setConverter(new StringConverter<>() {
            @Override
            public String toString(final Logic value) {
                return value == null ? "" : String.valueOf(value.symbol());
            }

            @Override
            public Logic fromString(final String text) {
                throw new UnsupportedOperationException();
            }
        });
        this.triggerValueChoice.valueProperty().bindBidirectional(analyzer.triggerValueProperty());
        this.armButton.disableProperty().bind(Bindings.isEmpty(analyzer.triggerChoices()));
        analyzer.armedProperty().subscribe(this.armButton::setSelected);
        this.capacityChoice.getItems().setAll(Settings.ANALYZER_CAPACITIES);
        this.capacityChoice.setConverter(new StringConverter<>() {
            @Override
            public String toString(final Integer capacity) {
                return capacity == null ? "" : Messages.format("analyzer.events", capacity);
            }

            @Override
            public Integer fromString(final String text) {
                throw new UnsupportedOperationException();
            }
        });
        this.capacityChoice.setValue(analyzer.capacityProperty().get());
        analyzer.capacityProperty().subscribe(value -> this.capacityChoice.setValue(value.intValue()));
        this.capacityChoice.setOnAction(_ -> {
            if (this.capacityChoice.getValue() != null) {
                analyzer.capacityProperty().set(this.capacityChoice.getValue());
            }
        });
    }

    private void initializeBoard() {
        final var model = this.viewModel.board();
        this.boardView = new BoardView(model);
        this.board.getChildren().add(this.boardView);
        this.simulationLabel.textProperty().bind(model.simulationStatusProperty());
        this.zoomButton.textProperty().bind(this.boardView.zoomProperty()
                .map(zoom -> Messages.format("status.zoom", Math.round(zoom.doubleValue() * 100))));
        this.rootPane.sceneProperty().subscribe(scene -> {
            if (scene != null) {
                // further keys for the same commands: Ctrl+= without Shift on US keyboards, and the numeric keypad
                scene.getAccelerators().put(KeyCombination.keyCombination("Shortcut+Equals"), this.boardView::zoomIn);
                scene.getAccelerators().put(KeyCombination.keyCombination("Shortcut+Add"), this.boardView::zoomIn);
                scene.getAccelerators().put(KeyCombination.keyCombination("Shortcut+Subtract"),
                        this.boardView::zoomOut);
            }
        });
        model.runningProperty().subscribe(this.runButton::setSelected);
        this.speedChoice.getItems().setAll(BoardViewModel.SPEEDS);
        this.speedChoice.setConverter(new StringConverter<>() {
            @Override
            public String toString(final Long ticksPerSecond) {
                return ticksPerSecond == null ? ""
                        : ticksPerSecond == Simulation.TICKS_PER_SECOND ? Messages.format("speed.realTime")
                        : Messages.format("speed.ticks", ticksPerSecond);
            }

            @Override
            public Long fromString(final String text) {
                throw new UnsupportedOperationException();
            }
        });
        this.speedChoice.valueProperty().bindBidirectional(model.speedProperty());
        this.seedMenuItem.textProperty().bind(model.seedProperty().map(seed -> Messages.format(
                "menu.simulation.seed", seed)));
        // the content of a titled pane is not part of the scene graph before its skin exists, so lookupAll would not
        // find the items yet
        for (final var group : this.palette.getChildren()) {
            if (group instanceof final TitledPane pane && pane.getContent() instanceof final Pane content) {
                for (final var item : content.getChildren()) {
                    if (item instanceof final Label label && item.getStyleClass().contains("palette-item")) {
                        label.setGraphic(BoardView.glyph(List.of(), (String) item.getUserData()));
                        makeDraggable(item);
                    }
                }
            }
        }
    }

    private static void makeDraggable(final Node item) {
        item.setOnDragDetected(e -> {
            final var dragboard = item.startDragAndDrop(TransferMode.COPY);
            final var content = new ClipboardContent();
            content.putString(BoardView.DRAG_PREFIX + item.getUserData());
            dragboard.setContent(content);
            e.consume();
        });
    }

    private void initializeHierarchy() {
        final var hierarchy = this.viewModel.hierarchy();
        final var model = this.viewModel.board();
        this.extractMenuItem.disableProperty().bind(model.hasSelectionProperty().not());
        this.openInTabMenuItem.disableProperty().bind(model.hasSelectionProperty().not());
        hierarchy.getTabs().subscribe(this::showTabs);
        this.circuitTabs.getSelectionModel().selectedItemProperty().subscribe(tab -> {
            if (!this.updatingNavigation && tab != null) {
                hierarchy.open((Location) tab.getUserData());
            }
        });
        hierarchy.treeProperty().subscribe(this::showTree);
        this.hierarchyTree.setCellFactory(_ -> new TreeCell<>() {
            @Override
            protected void updateItem(final HierarchyViewModel.Node node, final boolean empty) {
                super.updateItem(node, empty);
                setText(empty || node == null ? null : node.label());
            }
        });
        this.hierarchyTree.getSelectionModel().selectedItemProperty().subscribe(item -> {
            if (!this.updatingNavigation && item != null) {
                hierarchy.open(item.getValue().location());
            }
        });
        hierarchy.getBreadcrumbs().subscribe(this::showBreadcrumbs);
        hierarchy.getProjectCircuits().subscribe(this::showProjectCircuits);
        hierarchy.currentProperty().subscribe(this::showLocation);
        showTabs();
        showBreadcrumbs();
        showProjectCircuits();
    }

    private void showTabs() {
        final var hierarchy = this.viewModel.hierarchy();
        this.updatingNavigation = true;
        try {
            final var tabs = new ArrayList<Tab>();
            for (final var location : hierarchy.getTabs()) {
                final var tab = new Tab(hierarchy.title(location));
                tab.setUserData(location);
                tab.setClosable(!tabs.isEmpty());
                tab.setOnCloseRequest(e -> {
                    e.consume();
                    hierarchy.close(location);
                });
                tabs.add(tab);
            }
            this.circuitTabs.getTabs().setAll(tabs);
            selectTab(hierarchy.currentProperty().get());
        } finally {
            this.updatingNavigation = false;
        }
    }

    private void selectTab(final Location location) {
        this.circuitTabs.getTabs().stream().filter(t -> t.getUserData().equals(location)).findFirst()
                .ifPresent(this.circuitTabs.getSelectionModel()::select);
    }

    private void showTree(final HierarchyViewModel.Node root) {
        this.updatingNavigation = true;
        try {
            this.hierarchyTree.setRoot(treeItem(root));
            // the names of the circuits may have changed
            this.circuitTabs.getTabs().forEach(tab -> tab.setText(this.viewModel.hierarchy()
                    .title((Location) tab.getUserData())));
            selectTreeItem(this.viewModel.hierarchy().currentProperty().get());
        } finally {
            this.updatingNavigation = false;
        }
    }

    private static TreeItem<HierarchyViewModel.Node> treeItem(final HierarchyViewModel.Node node) {
        final var item = new TreeItem<>(node);
        item.setExpanded(true);
        node.children().forEach(child -> item.getChildren().add(treeItem(child)));
        return item;
    }

    private void selectTreeItem(final Location location) {
        final var found = find(this.hierarchyTree.getRoot(), location);
        if (found == null) {
            this.hierarchyTree.getSelectionModel().clearSelection();
        } else {
            this.hierarchyTree.getSelectionModel().select(found);
        }
    }

    private static TreeItem<HierarchyViewModel.Node> find(final TreeItem<HierarchyViewModel.Node> item,
            final Location location) {
        if (item == null) {
            return null;
        }
        if (item.getValue().location().equals(location)) {
            return item;
        }
        for (final var child : item.getChildren()) {
            final var found = find(child, location);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private void showBreadcrumbs() {
        final var crumbs = this.viewModel.hierarchy().getBreadcrumbs();
        final var nodes = new ArrayList<Node>();
        for (var index = 0; index < crumbs.size(); index++) {
            final var crumb = crumbs.get(index);
            if (index > 0) {
                final var separator = new Label("›");
                separator.getStyleClass().add("breadcrumb-separator");
                nodes.add(separator);
            }
            if (index == crumbs.size() - 1) {
                final var label = new Label(crumb.label());
                label.getStyleClass().add("breadcrumb-current");
                nodes.add(label);
            } else {
                final var link = new Hyperlink(crumb.label());
                link.setOnAction(_ -> this.viewModel.hierarchy().open(crumb.location()));
                nodes.add(link);
            }
        }
        this.breadcrumbs.getChildren().setAll(nodes);
    }

    private void showProjectCircuits() {
        final var circuits = this.viewModel.hierarchy().getProjectCircuits();
        final var items = new ArrayList<Node>();
        for (final var circuit : circuits) {
            final var item = new Label(circuit.name(),
                    BoardView.glyph(this.viewModel.board().editor().project().circuits(), circuit.id()));
            item.setUserData(circuit.id());
            item.getStyleClass().add("palette-item");
            makeDraggable(item);
            items.add(item);
        }
        this.projectCircuitsPane.getChildren().setAll(items);
        this.projectCircuitsGroup.setVisible(!items.isEmpty());
        this.projectCircuitsGroup.setManaged(!items.isEmpty());
    }

    private void showLocation(final Location location) {
        this.updatingNavigation = true;
        try {
            selectTab(location);
            selectTreeItem(location);
        } finally {
            this.updatingNavigation = false;
        }
        if (this.boardView != null) {
            this.boardView.fit();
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
        final var rows = Map.ofEntries(Map.entry(Property.INPUTS, this.inputsRow),
                Map.entry(Property.DELAY, this.delayRow), Map.entry(Property.INITIAL, this.initialRow),
                Map.entry(Property.FREQUENCY, this.frequencyRow), Map.entry(Property.VALUE, this.valueRow),
                Map.entry(Property.COLOR, this.colorRow), Map.entry(Property.NAME, this.nameRow),
                Map.entry(Property.TEXT, this.textRow), Map.entry(Property.GROUP, this.groupRow),
                Map.entry(Property.BIT, this.bitRow), Map.entry(Property.LAMPS, this.lampsRow),
                Map.entry(Property.SIZE, this.sizeRow), Map.entry(Property.ADDRESS_BITS, this.addressBitsRow),
                Map.entry(Property.DATA_BITS, this.dataBitsRow), Map.entry(Property.CONTENT, this.contentRow));
        rows.forEach((property, row) -> {
            row.visibleProperty().bind(properties.availableProperty(property));
            row.managedProperty().bind(row.visibleProperty());
            row.disableProperty().bind(properties.editableProperty().not());
        });
        Map.of(Property.DELAY, this.delayField, Property.FREQUENCY,
                this.frequencyField, Property.NAME, this.nameField, Property.TEXT, this.textField,
                Property.GROUP, this.groupField, Property.BIT, this.bitField, Property.LAMPS, this.lampsField)
                .forEach((property, field) -> {
                    // keys that cannot lead to a valid value are refused while typing
                    field.setTextFormatter(new TextFormatter<String>(
                            change -> property.accepts(change.getControlNewText()) ? change : null));
                    properties.valueProperty(property).subscribe(field::setText);
                    // after a refused change the field shows the stored value again
                    field.setOnAction(_ -> {
                        properties.commit(property, field.getText());
                        field.setText(properties.valueProperty(property).get());
                    });
                    field.focusedProperty().subscribe(focused -> {
                        if (!focused) {
                            properties.commit(property, field.getText());
                            field.setText(properties.valueProperty(property).get());
                        }
                    });
                });
        Map.of(Property.INITIAL, this.initialCheck, Property.VALUE, this.valueCheck).forEach((property, check) -> {
            properties.valueProperty(property).subscribe(value -> check.setSelected("1".equals(value)));
            check.setOnAction(_ -> {
                properties.commit(property, check.isSelected() ? "1" : "0");
                check.setSelected("1".equals(properties.valueProperty(property).get()));
            });
        });
        bindChoice(this.inputsChoice, Property.INPUTS, INPUT_COUNTS, inputs -> inputs);
        bindChoice(this.colorChoice, Property.COLOR, Property.COLORS,
                color -> Messages.format("properties.color." + color));
        bindChoice(this.sizeChoice, Property.SIZE, Property.SIZES, size -> Messages.format("properties.size." + size));
        bindChoice(this.addressBitsChoice, Property.ADDRESS_BITS, BIT_COUNTS, bits -> bits);
        bindChoice(this.dataBitsChoice, Property.DATA_BITS, BIT_COUNTS, bits -> bits);
        initializeRomEditor(properties.rom());
    }

    /// Binds a choice box to a property: it shows the value of the selected component and commits the chosen one.
    private void bindChoice(final ChoiceBox<String> choice, final Property property, final List<String> items,
            final Function<String, String> label) {
        final var properties = this.viewModel.board().properties();
        choice.getItems().setAll(items);
        choice.setConverter(converter(label));
        properties.valueProperty(property).subscribe(value -> choice.setValue(value.isEmpty() ? null : value));
        choice.setOnAction(_ -> {
            if (choice.getValue() != null) {
                properties.commit(property, choice.getValue());
                choice.setValue(properties.valueProperty(property).get());
            }
        });
    }

    private void initializeRomEditor(final RomEditorViewModel rom) {
        this.romContentPane.getChildren().setAll(new RomContentView(rom));
        this.romViewChoice.getItems().setAll(RomEditorViewModel.View.values());
        this.romViewChoice.setConverter(converter(view -> Messages.format(switch (view) {
            case GRID_7 -> "properties.content.grid7";
            case GRID_8 -> "properties.content.grid8";
            case LIST -> "properties.content.list";
        })));
        this.romViewChoice.valueProperty().bindBidirectional(rom.viewProperty());
        this.romBaseBox.visibleProperty().bind(rom.viewProperty().isNotEqualTo(RomEditorViewModel.View.LIST));
        this.romBaseBox.managedProperty().bind(this.romBaseBox.visibleProperty());
        this.romBaseChoice.setConverter(converter(base -> rom.addressText(base) + "h"));
        // new items clear the choice, so it is set again
        rom.addressBitsProperty().subscribe(() -> {
            this.romBaseChoice.getItems().setAll(rom.bases());
            this.romBaseChoice.setValue(rom.baseProperty().get());
        });
        this.romBaseChoice.getItems().setAll(rom.bases());
        rom.baseProperty().subscribe(base -> this.romBaseChoice.setValue(base.intValue()));
        this.romBaseChoice.setOnAction(_ -> {
            if (this.romBaseChoice.getValue() != null) {
                rom.baseProperty().set(this.romBaseChoice.getValue());
            }
        });
        rom.hexProperty().subscribe(hex -> (hex ? this.romHexButton : this.romBinaryButton).setSelected(true));
        this.romHexButton.setOnAction(_ -> {
            rom.hexProperty().set(true);
            this.romHexButton.setSelected(true);
        });
        this.romBinaryButton.setOnAction(_ -> {
            rom.hexProperty().set(false);
            this.romBinaryButton.setSelected(true);
        });
    }

    private static <T> StringConverter<T> converter(final Function<T, String> label) {
        return new StringConverter<>() {
            @Override
            public String toString(final T value) {
                return value == null ? "" : label.apply(value);
            }

            @Override
            public T fromString(final String text) {
                throw new UnsupportedOperationException();
            }
        };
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
