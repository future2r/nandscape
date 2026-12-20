package name.ulbricht.nandscape.io;

import java.io.Serial;
import java.text.MessageFormat;
import java.util.List;

/// A project file cannot be read. The view shows the localized text of the [Problem] with its arguments; the
/// message of the exception is the English text.
public final class FormatException extends Exception {

    @Serial
    private static final long serialVersionUID = 1L;

    /// What is wrong with the file.
    public enum Problem {

        /// The file is not well-formed XML; argument: the detail of the XML parser.
        NOT_XML("The file is not well-formed XML: {0}"),

        /// The root element is not `nandscape`.
        NOT_A_PROJECT("The file is not a nandscape project"),

        /// The file was written by a newer version; argument: its format version.
        NEWER_VERSION("The file has format version {0}, which needs a newer nandscape"),

        /// An element is not part of the format; argument: its name.
        UNKNOWN_ELEMENT("Unknown element <{0}>"),

        /// A required attribute is missing; arguments: the element and the attribute.
        MISSING_ATTRIBUTE("The element <{0}> needs the attribute {1}"),

        /// An attribute is not a valid number; arguments: the attribute and its value.
        INVALID_NUMBER("The attribute {0} is not a valid number: {1}"),

        /// An endpoint of a wire is malformed; argument: the text.
        INVALID_ENDPOINT("Invalid wire end: {0}"),

        /// A component has a type that is neither a primitive, nor a library circuit, nor a circuit of the file;
        /// argument: the type.
        UNKNOWN_TYPE("Unknown component type {0}"),

        /// An id is used twice; argument: the id.
        DUPLICATE_ID("The id {0} is used twice"),

        /// The main circuit is not in the file; argument: its id.
        UNKNOWN_MAIN("The main circuit {0} is missing");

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

    /// The line of the problem, or 0 if unknown.
    private final int line;

    /// Creates the exception.
    ///
    /// @param problem   what is wrong
    /// @param line      the line in the file, or 0 if unknown
    /// @param arguments the values for the placeholders of the text
    public FormatException(final Problem problem, final int line, final String... arguments) {
        super((line > 0 ? "Line " + line + ": " : "") + MessageFormat.format(problem.text(), (Object[]) arguments));
        this.problem = problem;
        this.line = line;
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

    /// Returns the line of the problem.
    ///
    /// @return the line, from 1, or 0 if unknown
    public int line() {
        return this.line;
    }
}
