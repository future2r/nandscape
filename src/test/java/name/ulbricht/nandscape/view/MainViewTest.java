package name.ulbricht.nandscape.view;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import javafx.application.ColorScheme;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import name.ulbricht.nandscape.NandscapeApp;
import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.InMemoryPreferencesFactory;
import name.ulbricht.nandscape.settings.SettingsStore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Operates the content of the main window. JavaFX runs on its headless platform (`test.jvm.options` in the
/// POM), so the tests need no display and open no window.
class MainViewTest {

    private static final int WIDTH = 1200;
    private static final int HEIGHT = 780;

    private static Locale defaultLocale;

    @BeforeAll
    static void startToolkit() throws Exception {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
        final var started = new CompletableFuture<Void>();
        // closing a window must not end JavaFX for the tests that follow
        Platform.setImplicitExit(false);
        Platform.startup(() -> started.complete(null));
        started.get(30, TimeUnit.SECONDS);
    }

    @AfterAll
    static void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    @BeforeEach
    void clearPreferences() {
        InMemoryPreferencesFactory.reset();
    }

    @Test
    void showsTheReadyStatus() throws Exception {
        onFxThread(() -> {
            final var window = new Window();
            assertEquals("Ready", window.<Label>control("statusLabel").getText());
            return null;
        });
    }

    @Test
    void boardIsGreenInBothColorSchemes() throws Exception {
        onFxThread(() -> {
            final var window = new Window();
            final var board = window.<Pane>control("board");
            final var green = Color.web("#1c6b44");
            assertEquals(green, board.getBackground().getFills().getFirst().getFill());

            window.viewModel.appearanceProperty().set(Appearance.DARK);
            window.layout();
            assertEquals(green, board.getBackground().getFills().getFirst().getFill());
            return null;
        });
    }

    @Test
    void appearanceMenuSetsTheColorScheme() throws Exception {
        onFxThread(() -> {
            final var window = new Window();
            assertTrue(window.<RadioMenuItem>control("systemMenuItem").isSelected());

            window.<RadioMenuItem>control("darkMenuItem").fire();
            assertEquals(Appearance.DARK, window.viewModel.appearanceProperty().get());
            assertEquals(ColorScheme.DARK, window.scene.getPreferences().getColorScheme());
            assertFalse(window.<RadioMenuItem>control("systemMenuItem").isSelected());

            window.<RadioMenuItem>control("lightMenuItem").fire();
            assertEquals(ColorScheme.LIGHT, window.scene.getPreferences().getColorScheme());
            return null;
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
        onFxThread(() -> null);
        onFxThread(() -> {
            app.stop();
            stage.close();
            return null;
        });

        final var window = new SettingsStore().load().window().orElseThrow();
        assertEquals(40, window.x());
        assertEquals(50, window.y());
        assertEquals(900, window.width());
        assertEquals(600, window.height());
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
            window.layout();
            return window.scene.snapshot(null);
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

        void layout() {
            this.scene.getRoot().applyCss();
            this.scene.getRoot().layout();
        }

        @SuppressWarnings("unchecked")
        <T> T control(final String id) {
            return (T) this.loader.getNamespace().get(id);
        }
    }
}
