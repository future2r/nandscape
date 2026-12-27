package name.ulbricht.nandscape.view;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@ExtendWith(EnglishLocale.class)
class AboutViewModelTest {

    @Test
    void showsTheVersionsItIsGiven() {
        final var about = new AboutViewModel(Optional.of("1.2.3"), "27+5", "27.0.1", "Linux 6.1 (amd64)");
        assertEquals("Version 1.2.3", about.getVersion());
        assertEquals("27+5", about.getJavaVersion());
        assertEquals("27.0.1", about.getJavaFxVersion());
        assertEquals("Linux 6.1 (amd64)", about.getOperatingSystem());
    }

    @Test
    void aBuildWithoutModuleVersionIsADevelopmentVersion() {
        assertEquals("Development version",
                new AboutViewModel(Optional.empty(), "27", "27", "os").getVersion());
        assertEquals("Development version", new AboutViewModel(Optional.of(" "), "27", "27", "os").getVersion());
    }

    @Test
    void theRunningApplicationReportsItsPlatform() {
        final var about = new AboutViewModel();
        assertEquals(Runtime.version().toString(), about.getJavaVersion());
        assertFalse(about.getOperatingSystem().isBlank());
    }
}
