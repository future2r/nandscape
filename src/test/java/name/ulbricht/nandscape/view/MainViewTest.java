package name.ulbricht.nandscape.view;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Orientation;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TreeView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import name.ulbricht.nandscape.NandscapeApp;
import name.ulbricht.nandscape.io.ProjectReader;
import name.ulbricht.nandscape.library.BuiltInLibrary;
import name.ulbricht.nandscape.library.Examples;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.InMemoryPreferencesFactory;
import name.ulbricht.nandscape.settings.SettingsStore;
import name.ulbricht.nandscape.sim.Logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Operates the content of the main window. JavaFX runs on its headless platform (`test.jvm.options` in the
/// POM), so the tests need no display and open no window.
@ExtendWith(EnglishLocale.class)
class MainViewTest {

    private static final int WIDTH = 1200;
    private static final int HEIGHT = 780;
    /// How often the analyzer of the screenshot zooms in, so that it shows the scan of the rows.
    private static final int ANALYZER_ZOOM = 6;
    /// How long the example of the screenshot runs in real time.
    private static final long RUN_NANOS = 300_000_000L;

    @BeforeAll
    static void startToolkit() throws Exception {
        final var started = new CompletableFuture<Void>();
        // closing a window must not end JavaFX for the tests that follow
        Platform.setImplicitExit(false);
        Platform.startup(() -> started.complete(null));
        started.get(30, TimeUnit.SECONDS);
    }

    @BeforeEach
    void clearPreferences() {
        InMemoryPreferencesFactory.reset();
    }

    @Test
    void theInputsChoiceChangesTheGateAndMakesRoomBelowIt() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final var board = window.viewModel.board();
            board.place("and", 10, 10);
            final ChoiceBox<String> inputs = window.control("inputsChoice");
            assertEquals("2", inputs.getValue());
            inputs.setValue("3");
            assertEquals(Optional.of("3"),
                    board.editor().circuit().component("u1").orElseThrow().property("inputs"));

            // a gate right below makes room for a fourth input
            assertTrue(board.place("and", 10, 18).isPresent());
            click(board, 12, 12);
            inputs.setValue("4");
            assertEquals("4", inputs.getValue());
            assertEquals(20, board.editor().circuit().component("u2").orElseThrow().y());
        });
    }

    @Test
    void theDelayFieldTakesDigitsOnly() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            window.viewModel.board().place("and", 10, 10);
            final TextField delay = window.control("delayField");
            delay.appendText("x");
            assertEquals("1", delay.getText());
            delay.appendText("5");
            assertEquals("15", delay.getText());
        });
    }

    @Test
    void theValuesInALibraryCircuitAreShownButCannotBeChanged() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final var board = window.viewModel.board();
            final ChoiceBox<String> inputs = window.control("inputsChoice");
            board.place("and", 10, 10);
            inputs.setValue("4");
            assertTrue(board.place("lib:half-adder", 40, 0).isPresent());
            board.openSelection();
            click(board, 9.5, 2);
            assertEquals("2", inputs.getValue());
            assertTrue(inputs.getParent().isDisabled());
            assertEquals("lib:half-adder", board.editor().circuit().id());
        });
    }

    @Test
    void showsTheHierarchyTabsAndBreadcrumbs() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final var board = window.viewModel.board();
            openCounter(board);
            final TreeView<HierarchyViewModel.Node> tree = window.control("hierarchyTree");
            assertEquals("Counter demo", tree.getRoot().getValue().label());
            assertEquals(2, tree.getRoot().getChildren().getFirst().getChildren().size());
            assertEquals(2, window.<VBox>control("projectCircuitsPane").getChildren().size());

            // selecting a node in the tree opens a tab and shows the path in the breadcrumbs
            tree.getSelectionModel().select(tree.getRoot().getChildren().getFirst());
            final TabPane tabs = window.control("circuitTabs");
            assertEquals(List.of("Counter demo", "X1 · Counter 2 bit"),
                    tabs.getTabs().stream().map(Tab::getText).toList());
            assertEquals("X1 · Counter 2 bit", tabs.getSelectionModel().getSelectedItem().getText());
            assertEquals(3, window.<HBox>control("breadcrumbs").getChildren().size());

            // choosing the first tab goes back
            tabs.getSelectionModel().select(0);
            assertEquals(Location.main("main"), board.location());
            board.toggleGlassBox("x1");
            window.layout();
            window.scene.snapshot(null);
        });
    }

    @Test
    void theMenuOffersEveryExample() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final var ids = window.<Menu>control("examplesMenu").getItems().stream()
                    .flatMap(group -> ((Menu) group).getItems().stream()).map(MenuItem::getUserData).toList();
            assertEquals(Examples.IDS, ids);
        });
    }

    @Test
    void everyPaletteItemCanBeDragged() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final VBox palette = window.control("palette");
            var count = 0;
            for (final var group : palette.getChildren()) {
                if (group instanceof final TitledPane pane && pane.getContent() instanceof final Pane content) {
                    for (final var item : content.getChildren()) {
                        assertTrue(item.getOnDragDetected() != null, () -> "not draggable: " + item.getUserData());
                        assertTrue(((Label) item).getGraphic() instanceof BoardView,
                                () -> "no picture: " + item.getUserData());
                        count++;
                    }
                }
            }
            assertEquals(37, count);
        });
    }

    @Test
    void theWordsOfAWideRomFitIntoThePropertiesPanel() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final var board = window.viewModel.board();
            assertTrue(board.place("rom", 10, 10).isPresent());
            click(board, 12, 12);
            window.<ChoiceBox<String>>control("dataBitsChoice").setValue("8");
            window.<ToggleButton>control("romBinaryButton").fire();
            window.layout();
            final VBox pane = window.control("romContentPane");
            final var right = pane.localToScene(pane.getLayoutBounds()).getMaxX();
            final var fields = pane.lookupAll(".rom-word");
            assertEquals(7, fields.size());
            for (final var node : fields) {
                // neither squeezed nor beyond the panel, so that all eight digits can be seen
                final var field = (TextField) node;
                assertTrue(field.getWidth() >= field.prefWidth(-1) - 0.5,
                        () -> field.getWidth() + " narrower than " + field.prefWidth(-1));
                final var bounds = field.localToScene(field.getLayoutBounds());
                assertTrue(bounds.getMaxX() <= right + 0.5, () -> bounds + " beyond " + right);
            }
        });
    }

    @Test
    void showsTheReadyStatus() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            assertEquals("Ready", window.<Label>control("statusLabel").getText());
        });
    }

    @Test
    void workbenchIsGreyInBothColorSchemes() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final var board = window.<Pane>control("board");
            final var grey = Color.web("#3b4247");
            assertEquals(grey, board.getBackground().getFills().getFirst().getFill());

            window.viewModel.appearanceProperty().set(Appearance.DARK);
            window.layout();
            assertEquals(grey, board.getBackground().getFills().getFirst().getFill());
        });
    }

    @Test
    void boardShowsTheCircuitOfTheViewModel() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            drawLatch(window.viewModel.board());
            window.layout();
            final var boardView = window.boardView();
            assertTrue(boardView.getWidth() > 0);
            boardView.fit();
            assertTrue(boardView.getZoom() > 1, "zoom " + boardView.getZoom());
            assertEquals(8, window.viewModel.board().editor().circuit().components().size());
        });
    }

    @Test
    void zoomStepsAndActualSizeShowInTheStatusBar() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final var boardView = window.boardView();
            final var zoom = window.<Button>control("zoomButton");
            // the empty board is fitted into the window first
            assertTrue(boardView.getZoom() > 1, "zoom " + boardView.getZoom());
            zoom.fire();
            assertEquals(1, boardView.getZoom());
            assertEquals("100 %", zoom.getText());
            boardView.zoomIn();
            boardView.zoomIn();
            assertEquals("200 %", zoom.getText());
            boardView.zoomOut();
            assertEquals("150 %", zoom.getText());
            boardView.actualSize();
            assertEquals("100 %", zoom.getText());
            for (var step = 0; step < 10; step++) {
                boardView.zoomOut();
            }
            assertEquals("50 %", zoom.getText());
            for (var step = 0; step < 10; step++) {
                boardView.zoomIn();
            }
            assertEquals("600 %", zoom.getText());
        });
    }

    @Test
    void scrollBarsMoveTheBoardOnlyWhenItDoesNotFit() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            final var boardView = window.boardView();
            final var bars = boardView.getChildrenUnmodifiable().stream()
                    .filter(ScrollBar.class::isInstance).map(ScrollBar.class::cast).toList();
            assertEquals(2, bars.size());
            final var horizontal = bars.stream()
                    .filter(bar -> bar.getOrientation() == Orientation.HORIZONTAL).findFirst().orElseThrow();
            // fitted: everything is visible
            assertTrue(horizontal.isDisabled());
            boardView.zoomIn();
            boardView.zoomIn();
            assertFalse(horizontal.isDisabled());
            final var value = horizontal.getValue();
            final var target = value < horizontal.getMax() / 2 ? horizontal.getMax() : horizontal.getMin();
            horizontal.setValue(target);
            assertEquals(target, horizontal.getValue(), 0.5);
            boardView.fit();
            assertTrue(horizontal.isDisabled());
        });
    }

    @Test
    void appearanceMenuSetsTheColorScheme() throws Exception {
        runOnFxThread(() -> {
            final var window = new Window();
            assertTrue(window.<RadioMenuItem>control("systemMenuItem").isSelected());

            window.<RadioMenuItem>control("darkMenuItem").fire();
            assertEquals(Appearance.DARK, window.viewModel.appearanceProperty().get());
            assertEquals(ColorScheme.DARK, window.scene.getPreferences().getColorScheme());
            assertFalse(window.<RadioMenuItem>control("systemMenuItem").isSelected());

            window.<RadioMenuItem>control("lightMenuItem").fire();
            assertEquals(ColorScheme.LIGHT, window.scene.getPreferences().getColorScheme());
        });
    }

    @Test
    void applicationStoresTheWindowWhenItStops() throws Exception {
        final var app = new NandscapeApp();
        final var stage = onFxThread(() -> {
            final var started = new Stage();
            app.start(started);
            started.setX(40);
            started.setY(50);
            started.setWidth(900);
            started.setHeight(600);
            return started;
        });
        // the window is recorded once all events of the change have arrived
        runOnFxThread(() -> { });
        runOnFxThread(() -> {
            app.stop();
            stage.close();
        });

        final var window = new SettingsStore().load().window().orElseThrow();
        assertEquals(40, window.x());
        assertEquals(50, window.y());
        assertEquals(900, window.width());
        assertEquals(600, window.height());
    }

    @Test
    void aboutDialogFollowsTheColorSchemeOfTheWindowAndCloses() throws Exception {
        runOnFxThread(() -> {
            final var app = new Stage();
            final var window = new Window();
            app.setScene(window.scene);
            window.viewModel.appearanceProperty().set(Appearance.DARK);
            final var dialog = AboutViewController.createDialog(app);
            assertEquals(app, dialog.getOwner());
            assertEquals(ColorScheme.DARK, dialog.getScene().getPreferences().getColorScheme());
            assertEquals("About nandscape", dialog.getTitle());
            dialog.show();
            final var close = (Button) dialog.getScene().lookup(".button");
            assertEquals("Close", close.getText());
            final var name = (Label) dialog.getScene().lookup(".about-name");
            assertEquals("nandscape", name.getText());
            close.fire();
            assertFalse(dialog.isShowing());
        });
    }

    /// Renders a counter with its glass box open:
    /// `mvnw test -Dtest=MainViewTest -Dscreenshot.glassbox=target/glassbox.png`.
    @Test
    @EnabledIfSystemProperty(named = "screenshot.glassbox", matches = ".+")
    void renderGlassBox() throws Exception {
        final var image = onFxThread(() -> {
            final var window = new Window();
            final var board = window.viewModel.board();
            openCounter(board);
            board.toggleGlassBox("x1");
            window.layout();
            window.boardView().fit();
            return window.scene.snapshot(null);
        });
        write(image, Path.of(System.getProperty("screenshot.glassbox")));
    }

    /// Renders every library circuit, opened from an instance, into a folder:
    /// `mvnw test -Dtest=MainViewTest -Dscreenshot.library=target/library`.
    @Test
    @EnabledIfSystemProperty(named = "screenshot.library", matches = ".+")
    void renderLibrary() throws Exception {
        final var folder = Path.of(System.getProperty("screenshot.library"));
        Files.createDirectories(folder);
        for (final var id : BuiltInLibrary.IDS) {
            final var image = onFxThread(() -> {
                final var window = new Window();
                final var board = window.viewModel.board();
                board.place(Component.LIBRARY_PREFIX + id, 0, 0);
                board.openSelection();
                window.layout();
                window.boardView().fit();
                return window.scene.snapshot(null);
            });
            write(image, folder.resolve(id + ".png"));
        }
    }

    /// Renders every example, run for a few clock edges, into a folder: `-Dscreenshot.examples=target/examples`.
    @Test
    @EnabledIfSystemProperty(named = "screenshot.examples", matches = ".+")
    void renderExamples() throws Exception {
        final var folder = Path.of(System.getProperty("screenshot.examples"));
        Files.createDirectories(folder);
        for (final var id : Examples.IDS) {
            final var image = onFxThread(() -> {
                final var window = new Window();
                window.viewModel.openExample(id);
                final var board = window.viewModel.board();
                board.analyzer().visibleProperty().set(true);
                for (var step = 0; step < 7; step++) {
                    board.step();
                }
                window.layout();
                window.boardView().fit();
                return window.scene.snapshot(null);
            });
            write(image, folder.resolve(id + ".png"));
        }
    }

    /// Renders the About dialog in light and dark:
    /// `mvnw test -Dtest=MainViewTest -Dscreenshot.about=target/about.png`, the dark one next to it.
    @Test
    @EnabledIfSystemProperty(named = "screenshot.about", matches = ".+")
    void renderAboutScreenshot() throws Exception {
        final var file = Path.of(System.getProperty("screenshot.about"));
        for (final var appearance : List.of(Appearance.LIGHT, Appearance.DARK)) {
            final var image = onFxThread(() -> {
                final var app = new Stage();
                final var window = new Window();
                app.setScene(window.scene);
                window.viewModel.appearanceProperty().set(appearance);
                final var dialog = AboutViewController.createDialog(app);
                dialog.show();
                dialog.getScene().getRoot().applyCss();
                dialog.getScene().getRoot().layout();
                final var snapshot = dialog.getScene().snapshot(null);
                dialog.hide();
                return snapshot;
            });
            write(image, appearance == Appearance.LIGHT ? file
                    : file.resolveSibling(file.getFileName().toString().replace(".png", "-dark.png")));
        }
    }

    /// Renders the light window in English, also for the picture in `README.md`:
    /// `mvnw test -Dtest=MainViewTest -Dscreenshot=docs/screenshot.png`.
    @Test
    @EnabledIfSystemProperty(named = "screenshot", matches = ".+")
    void renderScreenshot() throws Exception {
        write(renderWindow(Appearance.LIGHT), Path.of(System.getProperty("screenshot")));
    }

    /// Renders the dark window in German:
    /// `mvnw test -Dtest=MainViewTest -Dscreenshot.dark=target/screenshot-dark.png`.
    @Test
    @EnabledIfSystemProperty(named = "screenshot.dark", matches = ".+")
    void renderDarkScreenshot() throws Exception {
        Locale.setDefault(Locale.GERMANY);
        try {
            write(renderWindow(Appearance.DARK), Path.of(System.getProperty("screenshot.dark")));
        } finally {
            Locale.setDefault(Locale.US);
        }
    }

    private static WritableImage renderWindow(final Appearance appearance) throws Exception {
        return onFxThread(() -> {
            final var window = new Window();
            window.viewModel.appearanceProperty().set(appearance);
            // the digit on the dot matrix, with the ROM selected so that the panel shows its content
            window.viewModel.openExample("rom-matrix");
            final var board = window.viewModel.board();
            board.analyzer().visibleProperty().set(true);
            final var rom = board.editor().circuit().component("rom1").orElseThrow();
            click(board, rom.x() + 4, rom.y() + 2);
            board.properties().rom().baseProperty().set(8 * digit(board));
            for (var zoom = 0; zoom < ANALYZER_ZOOM; zoom++) {
                board.analyzer().zoomIn(WIDTH, WIDTH);
            }
            window.layout();
            window.boardView().fit();
            // a short run in real time, shorter than a period of the digit clock: every frame covers a whole row
            // scan, so the afterglow shows every row, also right after the pause
            board.toggleRunning();
            final var end = System.nanoTime() + RUN_NANOS;
            while (System.nanoTime() < end) {
                board.frame();
                Thread.sleep(2);
            }
            board.toggleRunning();
            return window.scene.snapshot(null);
        });
    }

    private static int digit(final BoardViewModel board) {
        var digit = 0;
        for (var bit = 0; bit < 4; bit++) {
            if (board.value(Endpoint.parse("x1.Q" + bit)) == Logic.ONE) {
                digit |= 1 << bit;
            }
        }
        return digit;
    }

    /// Draws an SR latch from two NOR gates with switches and LEDs, as in the milestone test, and sets it.
    private static void drawLatch(final BoardViewModel board) {
        board.drop("switch", 2, 1);
        board.drop("switch", 2, 11);
        board.drop("nor", 13, 2);
        board.drop("nor", 13, 12);
        board.drop("led", 23.5, 2);
        board.drop("led", 23.5, 12);
        board.drop("clock", 2.5, 20);
        board.drop("not", 13, 20);
        // every wire: start, the corners clicked on the way, end
        final double[][] wires = {
            {4, 1, 10, 1}, {4, 11, 10, 11}, {16, 2, 22, 2}, {16, 12, 22, 12},
            {16, 2, 18, 6, 8, 6, 8, 13, 10, 13}, {16, 12, 19, 8, 7, 8, 7, 3, 10, 3},
            {5, 20, 10, 20}};
        for (final var wire : wires) {
            click(board, wire[0], wire[1]);
            for (var index = 2; index < wire.length; index += 2) {
                click(board, wire[index], wire[index + 1]);
            }
        }
        board.toggleRunning();
        click(board, 1, 11);
        board.frame();
        board.toggleRunning();
        click(board, 13, 22);
    }

    private static void openCounter(final BoardViewModel board) throws Exception {
        try (var input = MainViewTest.class.getResourceAsStream("counter.nandscape")) {
            board.setProject(new ProjectReader().read(input));
        }
    }

    private static void click(final BoardViewModel board, final double x, final double y) {
        board.pressed(x, y, false);
        board.released(x, y);
    }

    private static void runOnFxThread(final Action action) throws Exception {
        onFxThread(() -> {
            action.run();
            return null;
        });
    }

    private static <T> T onFxThread(final Callable<T> action) throws Exception {
        final var result = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                result.complete(action.call());
            } catch (final Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return result.get(60, TimeUnit.SECONDS);
    }

    private static void write(final WritableImage image, final Path file) throws Exception {
        Files.createDirectories(file.toAbsolutePath().getParent());
        final var width = (int) image.getWidth();
        final var height = (int) image.getHeight();
        final var buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (var y = 0; y < height; y++) {
            for (var x = 0; x < width; x++) {
                buffered.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            }
        }
        ImageIO.write(buffered, "png", file.toFile());
    }

    @FunctionalInterface
    private interface Action {

        void run() throws Exception;
    }

    /// The content of the main window in a scene of its own.
    private static final class Window {

        private final MainViewModel viewModel;
        private final Scene scene;
        private final FXMLLoader loader;

        Window() throws Exception {
            this.loader = MainView.load();
            final Parent root = this.loader.getRoot();
            this.scene = new Scene(root, WIDTH, HEIGHT);
            this.viewModel = control("viewModel");
            layout();
        }

        BoardView boardView() {
            return this.loader.<MainViewController>getController().getBoardView();
        }

        void layout() {
            this.scene.getRoot().applyCss();
            this.scene.getRoot().layout();
        }

        /// Finds a control by its id, also in the panels that have FXML files of their own.
        @SuppressWarnings("unchecked")
        <T> T control(final String id) {
            final var own = this.loader.getNamespace().get(id);
            return (T) (own != null ? own : this.scene.getRoot().lookup("#" + id));
        }
    }
}
