package name.ulbricht.nandscape;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.compile.CompileException;
import name.ulbricht.nandscape.io.FormatException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesTest {

    private static final String BUNDLE = "name.ulbricht.nandscape.i18n.messages";

    @Test
    void germanTextsAreComplete() {
        final var english = ResourceBundle.getBundle(BUNDLE, Locale.ROOT);
        final var german = ResourceBundle.getBundle(BUNDLE, Locale.GERMAN);

        assertEquals(Locale.GERMAN, german.getLocale());
        // a bundle includes the keys of its parent: compare the files
        assertEquals(keysOf("messages.properties"), keysOf("messages_de.properties"));
        for (final var key : english.keySet()) {
            assertEquals(new MessageFormat(english.getString(key)).getFormatsByArgumentIndex().length,
                    new MessageFormat(german.getString(key)).getFormatsByArgumentIndex().length, key);
        }
    }

    @Test
    void everyProblemHasAText() {
        for (final var problem : FormatException.Problem.values()) {
            assertTrue(Messages.getBundle().containsKey("format." + problem.name()), problem.name());
        }
        for (final var problem : CompileException.Problem.values()) {
            assertTrue(Messages.getBundle().containsKey("compile." + problem.name()), problem.name());
        }
    }

    @Test
    void formatFillsInTheArguments() {
        assertEquals("nandscape", Messages.format("application.title"));
    }

    private static Set<Object> keysOf(final String file) {
        final var properties = new Properties();
        try (var input = Messages.class.getResourceAsStream("i18n/" + file)) {
            properties.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        return properties.keySet();
    }
}
