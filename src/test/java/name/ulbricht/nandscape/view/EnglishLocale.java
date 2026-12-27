package name.ulbricht.nandscape.view;

import java.util.Locale;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/// Runs the tests of a class with the English texts of the user interface, whatever the language of the computer.
final class EnglishLocale implements BeforeAllCallback, AfterAllCallback {

    private Locale defaultLocale;

    @Override
    public void beforeAll(final ExtensionContext context) {
        this.defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @Override
    public void afterAll(final ExtensionContext context) {
        Locale.setDefault(this.defaultLocale);
    }
}
