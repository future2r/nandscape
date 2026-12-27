package name.ulbricht.nandscape.view;

import java.util.List;
import java.util.function.Function;

import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Property;

/// Connects the controls of the properties panel with the [PropertiesViewModel]. Every property has a row, which is
/// shown while the selected component has the property.
public final class PropertiesPanelController {

    /// The numbers of inputs a gate can have.
    private static final List<String> INPUT_COUNTS = List.of("2", "3", "4");
    private static final List<String> BIT_COUNTS = List.of("1", "2", "3", "4", "5", "6", "7", "8");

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

    private PropertiesViewModel viewModel;

    /// Creates the controller; called by the FXML loader.
    public PropertiesPanelController() {
        // the set-up happens in setViewModel()
    }

    /// Connects the panel; called once.
    ///
    /// @param viewModel the properties
    void setViewModel(final PropertiesViewModel viewModel) {
        this.viewModel = viewModel;
        this.propertiesHeading.textProperty().bind(viewModel.headingProperty());
        this.propertiesDetails.textProperty().bind(viewModel.detailsProperty());
        this.propertiesDetails.visibleProperty().bind(viewModel.detailsProperty().isNotEmpty());
        this.propertiesDetails.managedProperty().bind(this.propertiesDetails.visibleProperty());
        bindField(Property.DELAY, this.delayRow, this.delayField);
        bindField(Property.FREQUENCY, this.frequencyRow, this.frequencyField);
        bindField(Property.NAME, this.nameRow, this.nameField);
        bindField(Property.LAMPS, this.lampsRow, this.lampsField);
        bindField(Property.GROUP, this.groupRow, this.groupField);
        bindField(Property.BIT, this.bitRow, this.bitField);
        bindField(Property.TEXT, this.textRow, this.textField);
        bindCheck(Property.INITIAL, this.initialRow, this.initialCheck);
        bindCheck(Property.VALUE, this.valueRow, this.valueCheck);
        bindChoice(Property.INPUTS, this.inputsRow, this.inputsChoice, INPUT_COUNTS, inputs -> inputs);
        bindChoice(Property.COLOR, this.colorRow, this.colorChoice, Property.COLORS,
                color -> Messages.format("properties.color." + color));
        bindChoice(Property.SIZE, this.sizeRow, this.sizeChoice, Property.SIZES,
                size -> Messages.format("properties.size." + size));
        bindChoice(Property.ADDRESS_BITS, this.addressBitsRow, this.addressBitsChoice, BIT_COUNTS, bits -> bits);
        bindChoice(Property.DATA_BITS, this.dataBitsRow, this.dataBitsChoice, BIT_COUNTS, bits -> bits);
        bindRow(Property.CONTENT, this.contentRow);
        initializeRomView(viewModel.rom());
        initializeRomBase(viewModel.rom());
        initializeRomFormat(viewModel.rom());
    }

    private void bindRow(final Property property, final VBox row) {
        row.visibleProperty().bind(this.viewModel.availableProperty(property));
        row.managedProperty().bind(row.visibleProperty());
        row.disableProperty().bind(this.viewModel.editableProperty().not());
    }

    private void bindField(final Property property, final VBox row, final TextField field) {
        bindRow(property, row);
        // keys that cannot lead to a valid value are refused while typing
        field.setTextFormatter(new TextFormatter<String>(
                change -> property.accepts(change.getControlNewText()) ? change : null));
        this.viewModel.valueProperty(property).subscribe(field::setText);
        field.setOnAction(_ -> commit(property, field));
        field.focusedProperty().subscribe(focused -> {
            if (!focused) {
                commit(property, field);
            }
        });
    }

    /// Commits the text of a field; after a refused change the field shows the stored value again.
    private void commit(final Property property, final TextField field) {
        this.viewModel.commit(property, field.getText());
        field.setText(this.viewModel.valueProperty(property).get());
    }

    private void bindCheck(final Property property, final VBox row, final CheckBox check) {
        bindRow(property, row);
        this.viewModel.valueProperty(property).subscribe(value -> check.setSelected("1".equals(value)));
        check.setOnAction(_ -> {
            this.viewModel.commit(property, check.isSelected() ? "1" : "0");
            check.setSelected("1".equals(this.viewModel.valueProperty(property).get()));
        });
    }

    private void bindChoice(final Property property, final VBox row, final ChoiceBox<String> choice,
            final List<String> items, final Function<String, String> label) {
        bindRow(property, row);
        choice.getItems().setAll(items);
        choice.setConverter(new LabelConverter<>(label));
        this.viewModel.valueProperty(property).subscribe(value -> choice.setValue(value.isEmpty() ? null : value));
        choice.setOnAction(_ -> {
            if (choice.getValue() != null) {
                this.viewModel.commit(property, choice.getValue());
                choice.setValue(this.viewModel.valueProperty(property).get());
            }
        });
    }

    private void initializeRomView(final RomEditorViewModel rom) {
        this.romContentPane.getChildren().setAll(new RomContentView(rom));
        this.romViewChoice.getItems().setAll(RomEditorViewModel.View.values());
        this.romViewChoice.setConverter(new LabelConverter<>(view -> Messages.format(switch (view) {
            case GRID_7 -> "properties.content.grid7";
            case GRID_8 -> "properties.content.grid8";
            case LIST -> "properties.content.list";
        })));
        this.romViewChoice.valueProperty().bindBidirectional(rom.viewProperty());
    }

    /// Connects the choice of the first address that a grid shows.
    private void initializeRomBase(final RomEditorViewModel rom) {
        this.romBaseBox.visibleProperty().bind(rom.viewProperty().isNotEqualTo(RomEditorViewModel.View.LIST));
        this.romBaseBox.managedProperty().bind(this.romBaseBox.visibleProperty());
        this.romBaseChoice.setConverter(new LabelConverter<>(base -> rom.addressText(base) + "h"));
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
    }

    private void initializeRomFormat(final RomEditorViewModel rom) {
        rom.hexProperty().subscribe(hex -> (hex ? this.romHexButton : this.romBinaryButton).setSelected(true));
        // a click on the selected button would deselect it
        this.romHexButton.setOnAction(_ -> {
            rom.hexProperty().set(true);
            this.romHexButton.setSelected(true);
        });
        this.romBinaryButton.setOnAction(_ -> {
            rom.hexProperty().set(false);
            this.romBinaryButton.setSelected(true);
        });
    }
}
