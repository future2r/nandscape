package name.ulbricht.nandscape.io;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.io.FormatException.Problem;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Junction;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.model.Project;
import name.ulbricht.nandscape.model.Projects;
import name.ulbricht.nandscape.model.Wire;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectIoTest {

    /// The example of the file format.
    private static final String EXAMPLE = """
            <nandscape version="1" main="main">
              <circuit id="main" name="Counter with display">
                <component id="c1" type="clock" x="1" y="6">
                  <property name="frequency" value="2"/>
                </component>
                <component id="u1" type="lib:decade-counter" x="8" y="4"/>
                <component id="g1" type="nand" x="20" y="8">
                  <property name="inputs" value="2"/>
                  <property name="delay" value="1"/>
                </component>
                <junction id="j1" x="14" y="8"/>
                <wire from="c1.out" to="u1.C">
                  <point x="5" y="8"/>
                </wire>
              </circuit>
              <circuit id="half-adder" name="My half adder">
                <component id="a" type="input-pin" x="1" y="2">
                  <property name="name" value="A"/>
                </component>
                <!-- ... -->
              </circuit>
            </nandscape>
            """;

    @Test
    void readsTheExample() throws Exception {
        final var project = read(EXAMPLE);

        assertEquals("main", project.main());
        assertEquals(2, project.circuits().size());
        final var main = project.mainCircuit().orElseThrow();
        assertEquals("Counter with display", main.name());
        assertEquals(Component.of("c1", "clock", 1, 6).with("frequency", "2"), main.component("c1").orElseThrow());
        assertEquals("lib:decade-counter", main.component("u1").orElseThrow().type());
        assertEquals(new Junction("j1", 14, 8), main.junction("j1").orElseThrow());
        assertEquals(new Wire(new Endpoint.PinEnd("c1", "out"), new Endpoint.PinEnd("u1", "C"),
                List.of(new Point(5, 8))), main.wires().getFirst());
        assertEquals("A", project.circuit("half-adder").orElseThrow().component("a").orElseThrow()
                .property("name").orElseThrow());
    }

    @Test
    void writtenProjectsAreReadBackUnchanged() throws Exception {
        final var withCorners = new Circuit("corners", "Wires with corners & <specials>",
                List.of(Component.of("s", "switch", 0, 0).with("initial", "1"),
                        Component.of("n", "note", 3, 9).with("text", "Reset \"at\" 10 – ok?")),
                List.of(new Junction("j1", 4, 4)),
                List.of(new Wire(Endpoint.parse("s.Y"), Endpoint.parse("j1"),
                        List.of(new Point(2, 0), new Point(2, 4)))));
        final var counter = Projects.counterProject();
        final var project = new Project("main", concat(counter.circuits(), withCorners));

        assertEquals(project, read(write(project)));
        // writing is stable
        assertEquals(write(project), write(read(write(project))));
    }

    @Test
    void writesIndentedXml() throws Exception {
        final var project = new Project("main", List.of(new Circuit("main", "Main",
                List.of(Component.of("g", "nand", 1, 2).with("delay", "3")), List.of(),
                List.of(Wire.of("g.Y", "g.A")))));
        assertEquals("""
                <?xml version="1.0" encoding="UTF-8"?>
                <nandscape version="1" main="main">
                    <circuit id="main" name="Main">
                        <component id="g" type="nand" x="1" y="2">
                            <property name="delay" value="3"/>
                        </component>
                        <wire from="g.Y" to="g.A"/>
                    </circuit>
                </nandscape>
                """, write(project));
    }

    @Test
    void olderAndCurrentVersionsAreAccepted() throws Exception {
        read("<nandscape version=\"0\" main=\"m\"><circuit id=\"m\"/></nandscape>");
        assertEquals("m", read("<nandscape version=\"1\" main=\"m\"><circuit id=\"m\"/></nandscape>")
                .mainCircuit().orElseThrow().name());
    }

    @Test
    void errorsAreReportedWithTheirLine() {
        assertProblem(Problem.NEWER_VERSION, 1, "<nandscape version=\"2\" main=\"m\"/>");
        assertProblem(Problem.NOT_A_PROJECT, 1, "<project/>");
        assertProblem(Problem.NOT_XML, 1, "<nandscape version=\"1\" main=\"m\">");
        assertProblem(Problem.MISSING_ATTRIBUTE, 1, "<nandscape main=\"m\"/>");
        assertProblem(Problem.INVALID_NUMBER, 1, "<nandscape version=\"one\" main=\"m\"/>");
        assertProblem(Problem.UNKNOWN_MAIN, 0, "<nandscape version=\"1\" main=\"m\"/>");
        assertProblem(Problem.UNKNOWN_ELEMENT, 3, """
                <nandscape version="1" main="m">
                  <circuit id="m">
                    <resistor id="r"/>
                  </circuit>
                </nandscape>""");
        assertProblem(Problem.UNKNOWN_ELEMENT, 3, """
                <nandscape version="1" main="m">
                  <circuit id="m">
                    <junction id="j" x="1" y="1"><point x="1" y="1"/></junction>
                  </circuit>
                </nandscape>""");
        assertProblem(Problem.UNKNOWN_TYPE, 2, """
                <nandscape version="1" main="m">
                  <circuit id="m">
                    <component id="r" type="resistor" x="1" y="1"/>
                  </circuit>
                </nandscape>""");
        assertProblem(Problem.DUPLICATE_ID, 4, """
                <nandscape version="1" main="m">
                  <circuit id="m">
                    <component id="a" type="nand" x="1" y="1"/>
                    <junction id="a" x="1" y="1"/>
                  </circuit>
                </nandscape>""");
        assertProblem(Problem.DUPLICATE_ID, 3, """
                <nandscape version="1" main="m">
                  <circuit id="m"/>
                  <circuit id="m"/>
                </nandscape>""");
        assertProblem(Problem.INVALID_ENDPOINT, 3, """
                <nandscape version="1" main="m">
                  <circuit id="m">
                    <wire from="a." to="b.A"/>
                  </circuit>
                </nandscape>""");
    }

    @Test
    void externalEntitiesAreNotResolved() {
        final var e = assertThrows(FormatException.class, () -> read("""
                <?xml version="1.0"?>
                <!DOCTYPE nandscape [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <nandscape version="1" main="&secret;"/>"""));
        assertTrue(e.problem() == Problem.NOT_XML || e.problem() == Problem.UNKNOWN_MAIN, e.getMessage());
    }

    private static void assertProblem(final Problem problem, final int line, final String xml) {
        final var e = assertThrows(FormatException.class, () -> read(xml), xml);
        assertEquals(problem, e.problem(), e.getMessage());
        assertEquals(line, e.line(), e.getMessage());
    }

    private static Project read(final String xml) throws FormatException, IOException {
        return new ProjectReader().read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static String write(final Project project) throws IOException {
        final var output = new ByteArrayOutputStream();
        new ProjectWriter().write(project, output);
        return output.toString(StandardCharsets.UTF_8);
    }

    private static List<Circuit> concat(final List<Circuit> circuits, final Circuit circuit) {
        final var all = new ArrayList<>(circuits);
        all.add(circuit);
        return all;
    }
}
