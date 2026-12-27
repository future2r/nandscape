package name.ulbricht.nandscape.view;

import java.io.IOException;
import java.io.UncheckedIOException;

import javafx.scene.text.Font;
import javafx.scene.text.Text;

/// The font of all lettering on the board, shipped with the application so that it looks the same everywhere.
enum BoardFont {

    MEDIUM("IBMPlexSansCondensed-Medium.ttf"),
    SEMI_BOLD("IBMPlexSansCondensed-SemiBold.ttf");

    /// Any size will do: the font is loaded for its name.
    private static final double LOADED_SIZE = 8;

    private final String fontName;

    BoardFont(final String file) {
        this.fontName = load(file);
    }

    private static String load(final String file) {
        try (var input = BoardFont.class.getResourceAsStream("/name/ulbricht/nandscape/fonts/" + file)) {
            final var font = input == null ? null : Font.loadFont(input, LOADED_SIZE);
            if (font == null) {
                throw new IllegalStateException("font not found: " + file);
            }
            return font.getName();
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /// Returns the font in a size in pixels.
    Font ofSize(final double size) {
        return new Font(this.fontName, size);
    }

    /// Returns the width of a text in pixels.
    static double widthOf(final String text, final Font font) {
        final var measured = new Text(text);
        measured.setFont(font);
        return measured.getLayoutBounds().getWidth();
    }
}
