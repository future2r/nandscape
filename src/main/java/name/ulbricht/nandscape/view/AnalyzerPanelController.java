package name.ulbricht.nandscape.view;

import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.sim.Logic;

/// Connects the controls of the analyzer panel with the [AnalyzerViewModel].
public final class AnalyzerPanelController {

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

    private AnalyzerViewModel viewModel;
    private AnalyzerView analyzerView;

    /// Creates the controller; called by the FXML loader.
    public AnalyzerPanelController() {
        // the set-up happens in setViewModel()
    }

    /// Connects the panel; called once.
    ///
    /// @param viewModel the analyzer
    void setViewModel(final AnalyzerViewModel viewModel) {
        this.viewModel = viewModel;
        this.analyzerView = new AnalyzerView(viewModel);
        this.analyzerScroll.setContent(this.analyzerView);
        this.analyzerPanel.visibleProperty().bind(viewModel.visibleProperty());
        this.analyzerPanel.managedProperty().bind(this.analyzerPanel.visibleProperty());
        this.analyzerFollowButton.disableProperty().bind(viewModel.followingProperty());
        initializeTrigger();
        initializeCapacity();
    }

    private void initializeTrigger() {
        this.triggerProbeChoice.setItems(this.viewModel.triggerChoices());
        this.triggerProbeChoice.valueProperty().bindBidirectional(this.viewModel.triggerProbeProperty());
        this.triggerValueChoice.getItems().setAll(Logic.ZERO, Logic.ONE);
        this.triggerValueChoice.setConverter(new LabelConverter<>(value -> String.valueOf(value.symbol())));
        this.triggerValueChoice.valueProperty().bindBidirectional(this.viewModel.triggerValueProperty());
        this.armButton.disableProperty().bind(Bindings.isEmpty(this.viewModel.triggerChoices()));
        this.viewModel.armedProperty().subscribe(this.armButton::setSelected);
    }

    private void initializeCapacity() {
        final var capacity = this.viewModel.capacityProperty();
        this.capacityChoice.getItems().setAll(Settings.ANALYZER_CAPACITIES);
        this.capacityChoice.setConverter(new LabelConverter<>(value -> Messages.format("analyzer.events", value)));
        capacity.subscribe(value -> this.capacityChoice.setValue(value.intValue()));
        this.capacityChoice.setOnAction(_ -> {
            if (this.capacityChoice.getValue() != null) {
                capacity.set(this.capacityChoice.getValue());
            }
        });
    }

    @FXML
    private void handleZoomIn() {
        this.analyzerView.zoomIn();
    }

    @FXML
    private void handleZoomOut() {
        this.analyzerView.zoomOut();
    }

    @FXML
    private void handleFollow() {
        this.viewModel.follow();
    }

    @FXML
    private void handleArm() {
        if (this.viewModel.armedProperty().get()) {
            this.viewModel.disarm();
        } else {
            this.viewModel.arm();
        }
    }
}
