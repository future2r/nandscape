package name.ulbricht.nandscape.model;

/// One end of a wire: a pin of a component or a junction.
public sealed interface Endpoint {

    /// Reads an endpoint as it is written in a file: `componentId.pinName` or a junction id.
    ///
    /// @param text the text
    /// @return the endpoint
    /// @throws IllegalArgumentException if the text is empty or has an empty part
    static Endpoint parse(final String text) {
        final var dot = text.indexOf('.');
        if (dot < 0) {
            return new JunctionEnd(text);
        }
        return new PinEnd(text.substring(0, dot), text.substring(dot + 1));
    }

    /// Returns the endpoint as it is written in a file.
    ///
    /// @return `componentId.pinName` or the junction id
    String text();

    /// Returns the part the end is connected to.
    ///
    /// @return the id of the component or junction
    String owner();

    /// A pin of a component.
    ///
    /// @param component the id of the component
    /// @param pin       the name of the pin
    record PinEnd(String component, String pin) implements Endpoint {

        /// Checks the parts.
        ///
        /// @throws IllegalArgumentException if a part is empty
        public PinEnd {
            if (component.isEmpty() || pin.isEmpty()) {
                throw new IllegalArgumentException("Incomplete pin " + component + "." + pin);
            }
        }

        @Override
        public String text() {
            return this.component + "." + this.pin;
        }

        @Override
        public String owner() {
            return this.component;
        }
    }

    /// A junction.
    ///
    /// @param junction the id of the junction
    record JunctionEnd(String junction) implements Endpoint {

        /// Checks the id.
        ///
        /// @throws IllegalArgumentException if the id is empty
        public JunctionEnd {
            if (junction.isEmpty()) {
                throw new IllegalArgumentException("Empty junction id");
            }
        }

        @Override
        public String text() {
            return this.junction;
        }

        @Override
        public String owner() {
            return this.junction;
        }
    }
}
