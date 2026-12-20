package name.ulbricht.nandscape.io;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import name.ulbricht.nandscape.io.FormatException.Problem;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.PrimitiveType;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Wire;

/// Reads a project from its XML file. Accepts every format version up to [ProjectFormat#VERSION]; a newer
/// version, an unknown element, an unknown component type or a missing main circuit is an error.
public final class ProjectReader {

    private XMLStreamReader xml;

    /// Creates a reader.
    public ProjectReader() {
        // the XML reader is created for every file
    }

    /// Reads a project.
    ///
    /// @param input the content of the file, UTF-8 unless the XML declaration says otherwise
    /// @return the project
    /// @throws FormatException if the content is not a valid project
    /// @throws IOException     if the input cannot be read
    public Project read(final InputStream input) throws FormatException, IOException {
        return read(input, true);
    }

    /// Reads a project, optionally without checking that every component type is known. A copied part of a
    /// circuit uses the circuits of the project it was copied from, which its own text does not contain.
    ///
    /// @param input      the content, UTF-8 unless the XML declaration says otherwise
    /// @param checkTypes `false` to accept instances of circuits that are not in the read project
    /// @return the project
    /// @throws FormatException if the content is not a valid project
    /// @throws IOException     if the input cannot be read
    public Project read(final InputStream input, final boolean checkTypes) throws FormatException, IOException {
        final var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        try {
            this.xml = factory.createXMLStreamReader(input);
            try {
                return readProject(checkTypes);
            } finally {
                this.xml.close();
            }
        } catch (final XMLStreamException e) {
            if (e.getCause() instanceof final IOException io) {
                throw io;
            }
            throw new FormatException(Problem.NOT_XML, e.getLocation() == null ? 0 : e.getLocation().getLineNumber(),
                    e.getMessage());
        }
    }

    private Project readProject(final boolean checkTypes) throws XMLStreamException, FormatException {
        this.xml.nextTag();
        if (!this.xml.getLocalName().equals(ProjectFormat.ROOT)) {
            throw error(Problem.NOT_A_PROJECT);
        }
        final var version = intAttribute(ProjectFormat.VERSION_ATTRIBUTE);
        if (version > ProjectFormat.VERSION) {
            throw error(Problem.NEWER_VERSION, String.valueOf(version));
        }
        final var main = attribute(ProjectFormat.MAIN);
        final var circuits = new ArrayList<Circuit>();
        final var circuitLines = new LinkedHashMap<String, Integer>();
        while (nextChild()) {
            expect(ProjectFormat.CIRCUIT);
            final var line = line();
            final var circuit = readCircuit();
            if (circuitLines.putIfAbsent(circuit.id(), line) != null) {
                throw new FormatException(Problem.DUPLICATE_ID, line, circuit.id());
            }
            circuits.add(circuit);
        }
        final var project = new Project(main, circuits);
        if (project.mainCircuit().isEmpty()) {
            throw new FormatException(Problem.UNKNOWN_MAIN, 0, main);
        }
        if (!checkTypes) {
            return project;
        }
        for (final var circuit : circuits) {
            for (final var component : circuit.components()) {
                checkType(project, component.type(), circuitLines.get(circuit.id()));
            }
        }
        return project;
    }

    private static void checkType(final Project project, final String type, final int line) throws FormatException {
        final var known = PrimitiveType.of(type).isPresent()
                || type.startsWith(Component.LIBRARY_PREFIX) && type.length() > Component.LIBRARY_PREFIX.length()
                || project.circuit(type).isPresent();
        if (!known) {
            throw new FormatException(Problem.UNKNOWN_TYPE, line, type);
        }
    }

    private Circuit readCircuit() throws XMLStreamException, FormatException {
        final var id = attribute(ProjectFormat.ID);
        final var name = optionalAttribute(ProjectFormat.NAME, id);
        final var components = new ArrayList<Component>();
        final var junctions = new ArrayList<Junction>();
        final var wires = new ArrayList<Wire>();
        final var ids = new HashSet<String>();
        while (nextChild()) {
            switch (this.xml.getLocalName()) {
                case ProjectFormat.COMPONENT -> {
                    final var component = readComponent();
                    unique(ids, component.id());
                    components.add(component);
                }
                case ProjectFormat.JUNCTION -> {
                    final var junction = new Junction(attribute(ProjectFormat.ID), intAttribute(ProjectFormat.X),
                            intAttribute(ProjectFormat.Y));
                    unique(ids, junction.id());
                    junctions.add(junction);
                    noChildren();
                }
                case ProjectFormat.WIRE -> wires.add(readWire());
                default -> throw error(Problem.UNKNOWN_ELEMENT, this.xml.getLocalName());
            }
        }
        return new Circuit(id, name, components, junctions, wires);
    }

    private Component readComponent() throws XMLStreamException, FormatException {
        final var id = attribute(ProjectFormat.ID);
        final var type = attribute(ProjectFormat.TYPE);
        final var x = intAttribute(ProjectFormat.X);
        final var y = intAttribute(ProjectFormat.Y);
        final Map<String, String> properties = new LinkedHashMap<>();
        while (nextChild()) {
            expect(ProjectFormat.PROPERTY);
            properties.put(attribute(ProjectFormat.NAME), attribute(ProjectFormat.VALUE));
            noChildren();
        }
        return new Component(id, type, x, y, properties);
    }

    private Wire readWire() throws XMLStreamException, FormatException {
        final var from = endpoint(ProjectFormat.FROM);
        final var to = endpoint(ProjectFormat.TO);
        final var points = new ArrayList<Point>();
        while (nextChild()) {
            expect(ProjectFormat.POINT);
            points.add(new Point(intAttribute(ProjectFormat.X), intAttribute(ProjectFormat.Y)));
            noChildren();
        }
        return new Wire(from, to, points);
    }

    private Endpoint endpoint(final String name) throws FormatException {
        final var text = attribute(name);
        try {
            return Endpoint.parse(text);
        } catch (IllegalArgumentException _) {
            throw error(Problem.INVALID_ENDPOINT, text);
        }
    }

    /// Moves to the next child element of the current element.
    ///
    /// @return `false` at the end of the current element
    private boolean nextChild() throws XMLStreamException {
        return this.xml.nextTag() == XMLStreamConstants.START_ELEMENT;
    }

    private void noChildren() throws XMLStreamException, FormatException {
        if (nextChild()) {
            throw error(Problem.UNKNOWN_ELEMENT, this.xml.getLocalName());
        }
    }

    private void expect(final String element) throws FormatException {
        if (!this.xml.getLocalName().equals(element)) {
            throw error(Problem.UNKNOWN_ELEMENT, this.xml.getLocalName());
        }
    }

    private void unique(final Set<String> ids, final String id) throws FormatException {
        if (!ids.add(id)) {
            throw error(Problem.DUPLICATE_ID, id);
        }
    }

    private String attribute(final String name) throws FormatException {
        final var value = this.xml.getAttributeValue(null, name);
        if (value == null) {
            throw error(Problem.MISSING_ATTRIBUTE, this.xml.getLocalName(), name);
        }
        return value;
    }

    private String optionalAttribute(final String name, final String fallback) {
        final var value = this.xml.getAttributeValue(null, name);
        return value == null ? fallback : value;
    }

    private int intAttribute(final String name) throws FormatException {
        final var value = attribute(name);
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException _) {
            throw error(Problem.INVALID_NUMBER, name, value);
        }
    }

    private int line() {
        return this.xml.getLocation().getLineNumber();
    }

    private FormatException error(final Problem problem, final String... arguments) {
        return new FormatException(problem, line(), arguments);
    }
}
