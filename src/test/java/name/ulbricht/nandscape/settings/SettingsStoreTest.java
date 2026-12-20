package name.ulbricht.nandscape.settings;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.prefs.Preferences;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SettingsStoreTest {

    @BeforeEach
    void clearPreferences() {
        InMemoryPreferencesFactory.reset();
    }

    @Test
    void firstStartUsesTheDefaults() {
        assertEquals(Settings.DEFAULTS, new SettingsStore().load());
    }

    @Test
    void loadsWhatWasSaved() {
        final var settings = new Settings(Optional.of(new WindowState(-100, 20, 900, 600, true)), Appearance.DARK,
                List.of(Path.of("b.nandscape").toAbsolutePath(), Path.of("a.nandscape").toAbsolutePath()), 100_000);
        new SettingsStore().save(settings);

        assertEquals(settings, new SettingsStore().load());
    }

    @Test
    void damagedValuesAreReplacedByDefaults() {
        final var node = Preferences.userRoot().node("name/ulbricht/nandscape");
        node.put("appearance", "PINK");
        node.node("window").put("width", "900");
        node.putInt("analyzerCapacity", 12_345);

        assertEquals(Settings.DEFAULTS, new SettingsStore().load());
    }

    @Test
    void fewerRecentFilesRemoveTheOldOnes() {
        final var store = new SettingsStore();
        final var a = Path.of("a.nandscape").toAbsolutePath();
        final var b = Path.of("b.nandscape").toAbsolutePath();
        store.save(new Settings(Optional.empty(), Appearance.LIGHT, List.of(a, b), 1_000));
        store.save(new Settings(Optional.empty(), Appearance.LIGHT, List.of(b), 1_000));

        assertEquals(List.of(b), store.load().recentFiles());
    }

    @Test
    void aWindowWithoutSizeIsIgnored() {
        final var window = Preferences.userRoot().node("name/ulbricht/nandscape/window");
        window.putDouble("x", 10);
        window.putDouble("y", 10);
        window.putDouble("width", 0);
        window.putDouble("height", 600);

        assertEquals(Optional.empty(), new SettingsStore().load().window());
    }
}
