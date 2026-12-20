package name.ulbricht.nandscape.view;

import java.util.Optional;

import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;

/// The system clipboard as a [TextClipboard].
final class FxClipboard implements TextClipboard {

    /// Creates the clipboard.
    FxClipboard() {
        // the system clipboard is looked up for every access
    }

    @Override
    public Optional<String> getText() {
        final var clipboard = Clipboard.getSystemClipboard();
        return clipboard.hasString() ? Optional.of(clipboard.getString()) : Optional.empty();
    }

    @Override
    public void setText(final String text) {
        final var content = new ClipboardContent();
        content.putString(text);
        Clipboard.getSystemClipboard().setContent(content);
    }
}
