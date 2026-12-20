package name.ulbricht.nandscape.view;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Footprint;
import name.ulbricht.nandscape.edit.Property;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.RomContent;

/// The properties panel: what the selected component is and the values the user can change. Each [Property] has a
/// row that is shown only if the component has it.
public final class PropertiesViewModel {

    private final ReadOnlyStringWrapper heading = new ReadOnlyStringWrapper(this, "heading");
    private final ReadOnlyStringWrapper details = new ReadOnlyStringWrapper(this, "details");
    private final Map<Property, ReadOnlyBooleanWrapper> available = new EnumMap<>(Property.class);
    private final Map<Property, ReadOnlyStringWrapper> values = new EnumMap<>(Property.class);
    private final ReadOnlyBooleanWrapper editable = new ReadOnlyBooleanWrapper(this, "editable", true);
    private final BiConsumer<Property, String> committer;
    private final RomEditorViewModel rom;

    /// Creates the panel.
    ///
    /// @param committer receives a value the user entered
    PropertiesViewModel(final BiConsumer<Property, String> committer) {
        this.committer = committer;
        this.rom = new RomEditorViewModel(text -> committer.accept(Property.CONTENT, text));
        for (final var property : Property.values()) {
            this.available.put(property, new ReadOnlyBooleanWrapper(this, property.key() + "Available"));
            this.values.put(property, new ReadOnlyStringWrapper(this, property.key()));
        }
        showSelection(0);
    }

    /// The heading: designator and type of the selected component, or how many parts are selected.
    ///
    /// @return the observable text
    public ReadOnlyStringProperty headingProperty() {
        return this.heading.getReadOnlyProperty();
    }

    /// Further facts about the selected component, such as the pins and gates of a sub-circuit.
    ///
    /// @return the observable text; empty if there are none
    public ReadOnlyStringProperty detailsProperty() {
        return this.details.getReadOnlyProperty();
    }

    /// Whether the selected component has a property.
    ///
    /// @param property the property
    /// @return the observable flag
    public ReadOnlyBooleanProperty availableProperty(final Property property) {
        return this.available.get(property).getReadOnlyProperty();
    }

    /// The value of a property of the selected component, as stored or as its default.
    ///
    /// @param property the property
    /// @return the observable value
    public ReadOnlyStringProperty valueProperty(final Property property) {
        return this.values.get(property).getReadOnlyProperty();
    }

    /// The content editor, which shows the selected ROM.
    ///
    /// @return the editor
    public RomEditorViewModel rom() {
        return this.rom;
    }

    /// Takes over a value the user entered. An invalid value is refused with a hint, and the row shows the old value
    /// again.
    ///
    /// @param property the property
    /// @param text     the entered value
    public void commit(final Property property, final String text) {
        if (!text.equals(this.values.get(property).get())) {
            this.committer.accept(property, text);
        }
    }

    /// Whether the values can be changed; not in a circuit of the library.
    ///
    /// @return the observable flag
    public ReadOnlyBooleanProperty editableProperty() {
        return this.editable.getReadOnlyProperty();
    }

    /// Sets whether the values can be changed.
    ///
    /// @param value `false` for a circuit of the library
    void setEditable(final boolean value) {
        this.editable.set(value);
    }

    /// Shows a single component.
    ///
    /// @param component the component
    /// @param typeName  the name of its type for the user
    /// @param details   further facts, or empty
    void show(final Component component, final String typeName, final String details) {
        this.heading.set(Messages.format("properties.component", component.id().toUpperCase(Locale.ROOT),
                typeName));
        this.details.set(details);
        final var type = component.primitive();
        if (type.filter(PrimitiveType.ROM::equals).isPresent()) {
            this.rom.show(RomContent.of(component), Footprint.addressBits(component), Footprint.dataBits(component));
        }
        for (final var property : Property.values()) {
            final var applies = type.isPresent() && property.appliesTo(type.get());
            // the value first, so that a row that appears shows it right away
            this.values.get(property).set(applies ? value(component, property) : "");
            this.available.get(property).set(applies);
        }
    }

    /// Shows that no single component is selected.
    ///
    /// @param count the number of selected parts
    void showSelection(final int count) {
        this.heading.set(count == 0 ? Messages.format("properties.none")
                : Messages.format("properties.many", count));
        this.details.set("");
        for (final var property : Property.values()) {
            this.available.get(property).set(false);
            this.values.get(property).set("");
        }
    }

    /// Returns the name of a primitive type for the user, as in the palette.
    ///
    /// @param type the type
    /// @return the localized name
    static String typeName(final PrimitiveType type) {
        final var id = type.id();
        final var key = new StringBuilder();
        for (var index = 0; index < id.length(); index++) {
            final var c = id.charAt(index);
            if (c == '-' && index + 1 < id.length()) {
                index++;
                key.append(Character.toUpperCase(id.charAt(index)));
            } else {
                key.append(c);
            }
        }
        return Messages.format("palette." + key);
    }

    private static String value(final Component component, final Property property) {
        final Optional<String> stored = component.property(property.key());
        if (property == Property.INPUTS) {
            return String.valueOf(Footprint.gateInputs(component));
        }
        return stored.orElse(property == Property.NAME ? component.id() : property.defaultValue());
    }
}
