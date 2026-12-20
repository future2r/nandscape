package name.ulbricht.nandscape.view;

import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.settings.WindowState;

import static org.junit.jupiter.api.Assertions.assertEquals;

/// Tests the view model without JavaFX running.
class MainViewModelTest {

    private static Locale defaultLocale;

    @BeforeAll
    static void useEnglish() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterAll
    static void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    @Test
    void startsEmpty() {
        final var viewModel = new MainViewModel();

        assertEquals("nandscape", viewModel.titleProperty().get());
        assertEquals("Ready", viewModel.statusProperty().get());
        assertEquals(Appearance.SYSTEM, viewModel.appearanceProperty().get());
    }

    @Test
    void takesOverAndReturnsTheSettings() {
        final var viewModel = new MainViewModel();
        final var window = new WindowState(10, 20, 800, 600, false);

        viewModel.applySettings(new Settings(Optional.empty(), Appearance.DARK));

        assertEquals(Appearance.DARK, viewModel.appearanceProperty().get());
        assertEquals(new Settings(Optional.of(window), Appearance.DARK), viewModel.getSettings(window));
    }
}
