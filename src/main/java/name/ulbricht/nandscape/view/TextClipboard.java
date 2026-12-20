package name.ulbricht.nandscape.view;

import java.util.Optional;

/// The clipboard as text. The view uses the system clipboard; tests use a field.
public interface TextClipboard {

    /// Returns the text on the clipboard.
    ///
    /// @return the text, or empty if the clipboard holds none
    Optional<String> getText();

    /// Puts a text on the clipboard.
    ///
    /// @param text the text
    void setText(String text);

    /// Returns a clipboard that only this application sees.
    ///
    /// @return a new, empty clipboard
    static TextClipboard inMemory() {
        return new TextClipboard() {

            private String text;

            @Override
            public Optional<String> getText() {
                return Optional.ofNullable(this.text);
            }

            @Override
            public void setText(final String newText) {
                this.text = newText;
            }
        };
    }
}
