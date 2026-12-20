package name.ulbricht.nandscape.io;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Wire;

/// Writes a project as XML in the current format version, UTF-8, indented by four spaces.
public final class ProjectWriter {

    private static final String INDENT = "    ";

    private XMLStreamWriter xml;
    private int depth;

    /// Creates a writer.
    public ProjectWriter() {
        // the XML writer is created for every file
    }

    /// Writes a project.
    ///
    /// @param project the project
    /// @param output  the stream to write to; it is flushed but not closed
    /// @throws IOException if the stream cannot be written
    public void write(final Project project, final OutputStream output) throws IOException {
        final Writer writer = new OutputStreamWriter(output, StandardCharsets.UTF_8);
        try {
            this.xml = XMLOutputFactory.newFactory().createXMLStreamWriter(writer);
            this.depth = 0;
            this.xml.writeStartDocument("UTF-8", "1.0");
            start(ProjectFormat.ROOT, false);
            this.xml.writeAttribute(ProjectFormat.VERSION_ATTRIBUTE, String.valueOf(ProjectFormat.VERSION));
            this.xml.writeAttribute(ProjectFormat.MAIN, project.main());
            for (final var circuit : project.circuits()) {
                writeCircuit(circuit);
            }
            end();
            this.xml.writeCharacters("\n");
            this.xml.writeEndDocument();
            this.xml.flush();
            writer.flush();
        } catch (final XMLStreamException e) {
            if (e.getCause() instanceof final IOException io) {
                throw io;
            }
            throw new IOException(e);
        }
    }

    private void writeCircuit(final Circuit circuit) throws XMLStreamException {
        start(ProjectFormat.CIRCUIT, false);
        this.xml.writeAttribute(ProjectFormat.ID, circuit.id());
        this.xml.writeAttribute(ProjectFormat.NAME, circuit.name());
        for (final var component : circuit.components()) {
            writeComponent(component);
        }
        for (final var junction : circuit.junctions()) {
            writeJunction(junction);
        }
        for (final var wire : circuit.wires()) {
            writeWire(wire);
        }
        end();
    }

    private void writeComponent(final Component component) throws XMLStreamException {
        final var empty = component.properties().isEmpty();
        start(ProjectFormat.COMPONENT, empty);
        this.xml.writeAttribute(ProjectFormat.ID, component.id());
        this.xml.writeAttribute(ProjectFormat.TYPE, component.type());
        this.xml.writeAttribute(ProjectFormat.X, String.valueOf(component.x()));
        this.xml.writeAttribute(ProjectFormat.Y, String.valueOf(component.y()));
        if (empty) {
            this.depth--;
            return;
        }
        for (final var property : component.properties().entrySet()) {
            start(ProjectFormat.PROPERTY, true);
            this.xml.writeAttribute(ProjectFormat.NAME, property.getKey());
            this.xml.writeAttribute(ProjectFormat.VALUE, property.getValue());
            this.depth--;
        }
        end();
    }

    private void writeJunction(final Junction junction) throws XMLStreamException {
        start(ProjectFormat.JUNCTION, true);
        this.xml.writeAttribute(ProjectFormat.ID, junction.id());
        this.xml.writeAttribute(ProjectFormat.X, String.valueOf(junction.x()));
        this.xml.writeAttribute(ProjectFormat.Y, String.valueOf(junction.y()));
        this.depth--;
    }

    private void writeWire(final Wire wire) throws XMLStreamException {
        final var empty = wire.points().isEmpty();
        start(ProjectFormat.WIRE, empty);
        this.xml.writeAttribute(ProjectFormat.FROM, wire.from().text());
        this.xml.writeAttribute(ProjectFormat.TO, wire.to().text());
        if (empty) {
            this.depth--;
            return;
        }
        for (final var point : wire.points()) {
            start(ProjectFormat.POINT, true);
            this.xml.writeAttribute(ProjectFormat.X, String.valueOf(point.x()));
            this.xml.writeAttribute(ProjectFormat.Y, String.valueOf(point.y()));
            this.depth--;
        }
        end();
    }

    /// Starts an element on a new, indented line.
    ///
    /// @param name  the element
    /// @param empty whether it has no content; the caller then only lowers the depth instead of calling [#end()]
    private void start(final String name, final boolean empty) throws XMLStreamException {
        this.xml.writeCharacters("\n" + INDENT.repeat(this.depth));
        if (empty) {
            this.xml.writeEmptyElement(name);
        } else {
            this.xml.writeStartElement(name);
        }
        this.depth++;
    }

    private void end() throws XMLStreamException {
        this.depth--;
        this.xml.writeCharacters("\n" + INDENT.repeat(this.depth));
        this.xml.writeEndElement();
    }
}
