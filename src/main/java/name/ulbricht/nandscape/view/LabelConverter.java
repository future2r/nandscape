package name.ulbricht.nandscape.view;

import java.util.function.Function;

import javafx.util.StringConverter;

/// Labels the items of a choice box, where nothing is typed.
///
/// @param <T> the type of the items
final class LabelConverter<T> extends StringConverter<T> {

    private final Function<T, String> label;

    /// Creates a converter.
    ///
    /// @param label returns the label of an item
    LabelConverter(final Function<T, String> label) {
        this.label = label;
    }

    @Override
    public String toString(final T value) {
        return value == null ? "" : this.label.apply(value);
    }

    @Override
    public T fromString(final String text) {
        throw new UnsupportedOperationException();
    }
}
