package name.ulbricht.nandscape.view;

import java.util.HashMap;
import java.util.Map;

import javafx.css.PseudoClass;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/// The grid of dots and the list of words of the ROM content editor, built from a [RomEditorViewModel]; the list
/// moves below the grid when it does not fit beside it. A click on a dot switches it; a word typed into the list is
/// taken over with Enter or when the field loses the focus.
final class RomContentView extends FlowPane {

    private static final PseudoClass ON = PseudoClass.getPseudoClass("on");
    private static final PseudoClass CURRENT = PseudoClass.getPseudoClass("current");

    private final RomEditorViewModel viewModel;
    private final GridPane grid = new GridPane();
    private final VBox list = new VBox();
    /// The rows of the list by address, to mark the current address without building the list again.
    private final Map<Integer, HBox> rows = new HashMap<>();

    /// Creates the view.
    ///
    /// @param viewModel the editor
    RomContentView(final RomEditorViewModel viewModel) {
        this.viewModel = viewModel;
        getStyleClass().add("rom-content");
        // as wide as the panel lets it be, not wider
        setPrefWrapLength(0);
        this.grid.getStyleClass().add("rom-grid");
        this.list.getStyleClass().add("rom-words");
        getChildren().addAll(this.grid, this.list);
        viewModel.contentProperty().subscribe(this::build);
        viewModel.viewProperty().subscribe(this::build);
        viewModel.baseProperty().subscribe(this::build);
        viewModel.hexProperty().subscribe(this::build);
        viewModel.addressBitsProperty().subscribe(this::build);
        viewModel.dataBitsProperty().subscribe(this::build);
        viewModel.currentAddressProperty().subscribe(this::markCurrent);
        build();
    }

    private void build() {
        buildGrid();
        buildList();
        markCurrent();
    }

    private void buildGrid() {
        this.grid.getChildren().clear();
        final var columns = this.viewModel.dataBitsProperty().get();
        for (var row = 0; row < this.viewModel.rows(); row++) {
            for (var column = 0; column < columns; column++) {
                final var cell = new Region();
                cell.getStyleClass().add("rom-cell");
                cell.pseudoClassStateChanged(ON, this.viewModel.dot(row, column));
                final var r = row;
                final var c = column;
                cell.setOnMouseClicked(_ -> this.viewModel.toggle(r, c));
                this.grid.add(cell, column, row);
            }
        }
        this.grid.setVisible(this.viewModel.rows() > 0);
        this.grid.setManaged(this.grid.isVisible());
    }

    private void buildList() {
        this.list.getChildren().clear();
        this.rows.clear();
        for (final int address : this.viewModel.listed()) {
            final var label = new Label(this.viewModel.addressText(address) + ":");
            label.getStyleClass().add("rom-address");
            final var row = new HBox(label, wordField(address));
            row.getStyleClass().add("rom-row");
            this.rows.put(address, row);
            this.list.getChildren().add(row);
        }
    }

    private TextField wordField(final int address) {
        final var field = new TextField(this.viewModel.wordText(address));
        field.getStyleClass().add("rom-word");
        field.setPrefColumnCount(this.viewModel.hexProperty().get() ? 2 : this.viewModel.dataBitsProperty().get());
        field.setTextFormatter(new TextFormatter<String>(
                change -> this.viewModel.accepts(change.getControlNewText()) ? change : null));
        field.setOnAction(_ -> enter(address, field));
        field.focusedProperty().subscribe(focused -> {
            if (!focused) {
                enter(address, field);
            }
        });
        return field;
    }

    private void enter(final int address, final TextField field) {
        if (!field.getText().equals(this.viewModel.wordText(address)) && !this.viewModel.enter(address,
                field.getText())) {
            field.setText(this.viewModel.wordText(address));
        }
    }

    private void markCurrent() {
        final var current = this.viewModel.currentAddressProperty().get();
        this.rows.forEach((address, row) -> row.pseudoClassStateChanged(CURRENT, address == current));
    }
}
