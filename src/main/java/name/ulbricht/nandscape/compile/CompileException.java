package name.ulbricht.nandscape.compile;

import java.io.Serial;
import java.text.MessageFormat;
import java.util.List;

/// A project cannot be turned into a netlist. The view shows the localized text of the [Problem] with its
/// arguments; the message of the exception is the English text.
public final class CompileException extends Exception {

    @Serial
    private static final long serialVersionUID = 1L;

    /// What is wrong with the project.
    public enum Problem {

        /// The main circuit is missing; argument: its id.
        NO_MAIN("The main circuit {0} is missing"),

        /// A component has a type that is neither a primitive nor a known circuit; arguments: the path of the
        /// component and its type.
        UNKNOWN_TYPE("{0} has the unknown type {1}"),

        /// A circuit contains itself; argument: the chain of circuits, separated by arrows.
        RECURSION("A circuit contains itself: {0}"),

        /// Two outputs drive the same net; arguments: the paths of the two output pins.
        TWO_DRIVERS("{0} and {1} drive the same net"),

        /// A wire ends at a component that does not exist; arguments: the circuit and the endpoint.
        UNKNOWN_COMPONENT("A wire in {0} ends at the unknown component of {1}"),

        /// A wire ends at a pin that the component does not have; arguments: the circuit and the endpoint.
        UNKNOWN_PIN("A wire in {0} ends at the unknown pin {1}"),

        /// A wire ends at a junction that does not exist; arguments: the circuit and the junction id.
        UNKNOWN_JUNCTION("A wire in {0} ends at the unknown junction {1}"),

        /// Two pins of a circuit have the same name; arguments: the circuit and the name.
        DUPLICATE_PIN("{0} has two pins named {1}"),

        /// A property has an invalid value; arguments: the path of the component, the property and the value.
        INVALID_PROPERTY("{0}: invalid value for {1}: {2}");

        private final String text;

        Problem(final String text) {
            this.text = text;
        }

        /// Returns the English text.
        ///
        /// @return the text, with `MessageFormat` placeholders for the arguments
        public String text() {
            return this.text;
        }
    }

    /// What is wrong.
    private final Problem problem;

    /// The values for the placeholders of the text.
    private final transient List<String> arguments;

    /// Creates the exception.
    ///
    /// @param problem   what is wrong
    /// @param arguments the values for the placeholders of the text
    public CompileException(final Problem problem, final String... arguments) {
        super(MessageFormat.format(problem.text(), (Object[]) arguments));
        this.problem = problem;
        this.arguments = List.of(arguments);
    }

    /// Returns what is wrong.
    ///
    /// @return the problem
    public Problem problem() {
        return this.problem;
    }

    /// Returns the values for the placeholders of the text.
    ///
    /// @return the arguments
    public List<String> arguments() {
        return this.arguments;
    }
}
