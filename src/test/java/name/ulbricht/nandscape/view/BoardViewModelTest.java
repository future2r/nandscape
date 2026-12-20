package name.ulbricht.nandscape.view;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Property;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Point;
import name.ulbricht.nandscape.sim.Logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Draws and operates circuits with the mouse, as the board view passes it on, in grid units.
class BoardViewModelTest {

    private static final long MILLISECOND = 1_000_000L;

    private final AtomicLong clock = new AtomicLong(1_000 * MILLISECOND);
    private final BoardViewModel board = new BoardViewModel(this.clock::get);

    /// The milestone: an SR latch from two NOR gates, drawn with the mouse and operated with two switches.
    @Test
    void norLatchCanBeDrawnAndOperated() {
        // R switch on top, S switch below, the two NOR gates and an LED on each output
        assertTrue(this.board.drop("switch", 2, 1));
        assertTrue(this.board.drop("switch", 2, 11));
        assertTrue(this.board.drop("nor", 13, 2));
        assertTrue(this.board.drop("nor", 13, 12));
        assertTrue(this.board.drop("led", 23.5, 2));
        assertTrue(this.board.drop("led", 23.5, 12));
        assertTrue(this.board.isOpenInput("u1", "A"));

        wire(4, 1, 10, 1);      // R → u1.A
        wire(4, 11, 10, 11);    // S → u2.A
        wire(16, 2, 22, 2);     // Q → LED d1
        wire(16, 12, 22, 12);   // not Q → LED d2
        wire(16.1, 2.1, 9.9, 13.1); // Q → u2.B
        wire(16, 12, 10, 3);    // not Q → u1.B
        assertEquals(6, this.board.editor().circuit().wires().size());
        assertFalse(this.board.isOpenInput("u1", "A"));
        assertFalse(this.board.isOpenInput("u2", "B"));

        this.board.toggleRunning();
        assertTrue(this.board.runningProperty().get());

        click(1, 11);   // set
        assertEquals(Logic.ONE, q());
        assertEquals(Logic.ZERO, notQ());
        click(1, 11);   // S back to 0: the latch holds
        assertEquals(Logic.ONE, q());

        click(1, 1);    // reset
        assertEquals(Logic.ZERO, q());
        assertEquals(Logic.ONE, notQ());
        click(1, 1);
        assertEquals(Logic.ZERO, q());
        assertEquals(Logic.ONE, notQ());
    }

    @Test
    void aButtonIsOneWhileItIsPressed() {
        this.board.drop("button", 2, 1);
        this.board.drop("led", 10, 1);
        wire(4, 1, 9, 1);
        this.board.toggleRunning();

        this.board.pressed(1.5, 1, false);
        advance();
        assertEquals(Logic.ONE, this.board.value(Endpoint.parse("d1.A")));
        this.board.released(1.5, 1);
        advance();
        assertEquals(Logic.ZERO, this.board.value(Endpoint.parse("d1.A")));
    }

    @Test
    void wiresBetweenTwoOutputsAreRefused() {
        this.board.drop("switch", 2, 1);
        this.board.drop("switch", 2, 7);
        wire(4, 1, 4, 7);
        assertTrue(this.board.editor().circuit().wires().isEmpty());
        assertEquals(Messages.format("status.twoDrivers"), this.board.hintProperty().get());
    }

    @Test
    void cornersAreFixedByClicks() {
        this.board.drop("switch", 2, 1);
        this.board.drop("led", 20, 9);
        this.board.pressed(4, 1, false);
        this.board.released(4, 1);
        assertEquals(Messages.format("status.wire"), this.board.hintProperty().get());

        this.board.moved(8.2, 4.9);
        assertEquals(new Point(8, 5), this.board.wirePreview().getLast());
        this.board.pressed(8.2, 4.9, false);
        this.board.released(8.2, 4.9);
        this.board.pressed(19, 9, false);

        final var wire = this.board.editor().circuit().wires().getFirst();
        assertEquals(List.of(new Point(8, 5)), wire.points());
        assertTrue(this.board.wirePreview().isEmpty());
    }

    @Test
    void escapeCancelsAWire() {
        this.board.drop("switch", 2, 1);
        this.board.pressed(4, 1, false);
        this.board.released(4, 1);
        this.board.cancel();
        this.board.pressed(10, 10, false);
        this.board.released(10, 10);
        assertTrue(this.board.editor().circuit().wires().isEmpty());
    }

    @Test
    void selectionCanBeMovedAndDeleted() {
        this.board.drop("not", 13, 2);
        this.board.drop("not", 13, 12);

        // rubber band around the upper gate
        this.board.pressed(8, -1, false);
        this.board.dragged(18, 5);
        assertTrue(this.board.rubberBand().isPresent());
        this.board.released(18, 5);
        assertTrue(this.board.isSelected("u1"));
        assertFalse(this.board.isSelected("u2"));

        this.board.pressed(13, 2, false);
        this.board.dragged(15.4, 3.2);
        assertEquals(new Point(2, 1), this.board.dragOffset());
        assertEquals(12, this.board.displayed().circuit().component("u1").orElseThrow().x());
        this.board.released(15.4, 3.2);
        final var moved = this.board.editor().circuit().component("u1").orElseThrow();
        assertEquals(new Point(12, 1), new Point(moved.x(), moved.y()));

        // a move onto the other gate is refused
        this.board.pressed(13, 3, false);
        this.board.released(13, 12);
        assertEquals(Messages.format("status.occupied"), this.board.hintProperty().get());
        assertEquals(1, this.board.editor().circuit().component("u1").orElseThrow().y());

        this.board.deleteSelection();
        assertEquals(1, this.board.editor().circuit().components().size());
        this.board.selectAll();
        assertTrue(this.board.isSelected("u2"));
    }

    @Test
    void theSimulationStatusShowsTimeAndPrimitives() {
        this.board.drop("clock", 2.5, 2);
        assertEquals(Messages.format("status.paused", 0.00001, 1), this.board.simulationStatusProperty().get());
        this.board.toggleRunning();
        this.clock.addAndGet(500 * MILLISECOND);
        this.board.frame();
        assertEquals(Messages.format("status.running", 0.50001, 1), this.board.simulationStatusProperty().get());
        this.board.toggleRunning();
        assertFalse(this.board.runningProperty().get());
    }

    @Test
    void mouseEditsCanBeUndoneAndRedone() {
        this.board.drop("not", 13, 2);
        this.board.drop("led", 23.5, 2);
        wire(16, 2, 22, 2);
        this.board.pressed(13, 2, false);
        this.board.dragged(13, 5);
        this.board.released(13, 5);
        assertEquals(3, this.board.editor().circuit().component("u1").orElseThrow().y());

        this.board.undo();
        assertEquals(0, this.board.editor().circuit().component("u1").orElseThrow().y());
        this.board.undo();
        assertTrue(this.board.editor().circuit().wires().isEmpty());
        this.board.undo();
        this.board.undo();
        assertTrue(this.board.editor().circuit().components().isEmpty());
        assertFalse(this.board.canUndoProperty().get());
        this.board.redo();
        this.board.redo();
        this.board.redo();
        assertEquals(1, this.board.editor().circuit().wires().size());
        assertTrue(this.board.canRedoProperty().get());
    }

    @Test
    void thePropertiesPanelShowsAndChangesTheSelectedComponent() {
        final var properties = this.board.properties();
        assertEquals(Messages.format("properties.none"), properties.headingProperty().get());

        this.board.drop("clock", 2.5, 2);
        assertEquals(Messages.format("properties.component", "Y1", Messages.format("palette.clock")),
                properties.headingProperty().get());
        assertTrue(properties.availableProperty(Property.FREQUENCY).get());
        assertFalse(properties.availableProperty(Property.DELAY).get());
        assertEquals("1", properties.valueProperty(Property.FREQUENCY).get());

        properties.commit(Property.FREQUENCY, "2,5");
        assertEquals("2.5", properties.valueProperty(Property.FREQUENCY).get());
        assertEquals(Optional.of("2.5"), this.board.editor().circuit().component("y1").orElseThrow()
                .property("frequency"));

        properties.commit(Property.FREQUENCY, "5000");
        assertEquals(Messages.format("status.invalidValue"), this.board.hintProperty().get());
        assertEquals("2.5", properties.valueProperty(Property.FREQUENCY).get());

        this.board.undo();
        this.board.drop("output-pin", 12, 2);
        assertEquals("p1", properties.valueProperty(Property.NAME).get());
        this.board.drop("nand", 12, 10);
        this.board.selectAll();
        assertEquals(Messages.format("properties.many", 3), properties.headingProperty().get());
        assertFalse(properties.availableProperty(Property.NAME).get());
    }

    @Test
    void theNumberOfInputsOfAGateCanBeChanged() {
        final var properties = this.board.properties();
        this.board.drop("and", 10, 10);
        assertEquals("2", properties.valueProperty(Property.INPUTS).get());

        properties.commit(Property.INPUTS, "3");
        assertEquals("3", properties.valueProperty(Property.INPUTS).get());
        final var gate = this.board.editor().circuit().component("u1").orElseThrow();
        assertEquals(Optional.of("3"), gate.property("inputs"));
        assertEquals(6, this.board.editor().footprint(gate).height());
    }

    private Logic q() {
        return this.board.value(Endpoint.parse("d1.A"));
    }

    private Logic notQ() {
        return this.board.value(Endpoint.parse("d2.A"));
    }

    private void wire(final double x1, final double y1, final double x2, final double y2) {
        this.board.pressed(x1, y1, false);
        this.board.dragged((x1 + x2) / 2, (y1 + y2) / 2);
        this.board.released(x2, y2);
    }

    private void click(final double x, final double y) {
        this.board.pressed(x, y, false);
        this.board.released(x, y);
        advance();
    }

    private void advance() {
        this.clock.addAndGet(MILLISECOND);
        this.board.frame();
    }
}
