package name.ulbricht.nandscape.view;

import java.io.IOException;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import name.ulbricht.nandscape.Messages;

/// Shows the About dialog: layout and fixed texts are in `AboutView.fxml`; this class only fills in the versions
/// from an [AboutViewModel] and closes the window.
public final class AboutViewController {

    @FXML
    private AboutViewModel viewModel;
    @FXML
    private Label versionLabel;
    @FXML
    private Label javaLabel;
    @FXML
    private Label javaFxLabel;
    @FXML
    private Label osLabel;
    @FXML
    private Button closeButton;

    /// Creates the controller; called by the FXML loader.
    public AboutViewController() {
        // the set-up happens in initialize()
    }

    @FXML
    private void initialize() {
        this.versionLabel.setText(this.viewModel.getVersion());
        this.javaLabel.setText(this.viewModel.getJavaVersion());
        this.javaFxLabel.setText(this.viewModel.getJavaFxVersion());
        this.osLabel.setText(this.viewModel.getOperatingSystem());
    }

    @FXML
    private void handleClose() {
        this.closeButton.getScene().getWindow().hide();
    }

    /// Creates the dialog: modal to its owner, with the style sheet and the color scheme of the owner.
    ///
    /// @param owner the main window
    /// @return the stage of the dialog, not yet shown
    /// @throws IOException if the FXML file cannot be loaded
    static Stage createDialog(final Window owner) throws IOException {
        final var loader = new FXMLLoader(AboutViewController.class.getResource("AboutView.fxml"),
                Messages.getBundle());
        final Parent root = loader.load();
        final var scene = new Scene(root);
        scene.getStylesheets().add(MainView.getStylesheet());
        final var stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setResizable(false);
        stage.setTitle(Messages.format("about.title", Messages.format("application.title")));
        if (owner instanceof final Stage ownerStage) {
            stage.getIcons().setAll(ownerStage.getIcons());
        }
        if (owner != null && owner.getScene() != null) {
            scene.getPreferences().colorSchemeProperty().bind(owner.getScene().getPreferences()
                    .colorSchemeProperty());
        }
        stage.setScene(scene);
        return stage;
    }
}
