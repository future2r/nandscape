package name.ulbricht.nandscape.view;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.edit.Editor;
import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.settings.Appearance;
import name.ulbricht.nandscape.settings.Settings;
import name.ulbricht.nandscape.settings.WindowState;
import name.ulbricht.nandscape.sim.Logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Tests the view model without JavaFX running, with dialogs that answer in code.
@ExtendWith(EnglishLocale.class)
class MainViewModelTest {

    private static final Location MAIN = Location.main("main");
    /// The instance of the counter that was made a sub-circuit.
    private static final Location COUNTER_TAB = MAIN.child("x1", "counter-2-bit");

    @TempDir
    private Path folder;

    private final FakeDialogs dialogs = new FakeDialogs();
    private final AtomicLong clock = new AtomicLong(1_000_000_000L);
    private final MainViewModel viewModel = new MainViewModel(this.clock::get);
    private final BoardViewModel board = this.viewModel.board();
    private final CounterDrawing counter = new CounterDrawing(this.board, this.clock);

    MainViewModelTest() {
        this.viewModel.setDialogs(this.dialogs);
        this.viewModel.setClipboard(TextClipboard.inMemory());
    }

    @Test
    void startsEmpty() {
        assertEquals("Untitled – nandscape", this.viewModel.titleProperty().get());
        assertEquals("Ready", this.viewModel.statusProperty().get());
        assertEquals(Appearance.SYSTEM, this.viewModel.appearanceProperty().get());
        assertFalse(this.viewModel.dirtyProperty().get());
    }

    @Test
    void takesOverAndReturnsTheSettings() {
        final var window = new WindowState(10, 20, 800, 600, false);
        final var recent = List.of(Path.of("x.nandscape"));

        this.viewModel.applySettings(new Settings(Optional.empty(), Appearance.DARK, recent, 1_000));

        assertEquals(Appearance.DARK, this.viewModel.appearanceProperty().get());
        assertEquals(recent, this.viewModel.getRecentFiles());
        assertEquals(new Settings(Optional.of(window), Appearance.DARK, recent, 1_000),
                this.viewModel.getSettings(window));
    }

    @Test
    void aCounterDrawnOnTheBoardCounts() {
        this.counter.draw(2);
        assertTrue(this.viewModel.dirtyProperty().get());
        assertEquals("Untitled* – nandscape", this.viewModel.titleProperty().get());

        this.board.toggleRunning();
        final var start = this.counter.count();
        for (var pulse = 1; pulse <= 3; pulse++) {
            this.counter.pulse();
            assertEquals((start + pulse) % 4, this.counter.count());
        }
    }

    @Test
    void aProjectIsSavedWithTheFileExtensionAndOpenedAgain() {
        this.counter.draw(2);
        final var file = this.folder.resolve("counter.nandscape");
        this.dialogs.files.add(this.folder.resolve("counter"));
        assertTrue(this.viewModel.save());
        assertTrue(Files.exists(file));
        assertFalse(this.viewModel.dirtyProperty().get());
        assertEquals("counter – nandscape", this.viewModel.titleProperty().get());
        final var saved = this.board.project();

        this.viewModel.newProject();
        assertTrue(this.board.editor().circuit().components().isEmpty());

        this.dialogs.files.add(file);
        this.viewModel.open();
        assertEquals(saved, this.board.project());
        assertEquals(Optional.of(file), this.viewModel.file());
        assertEquals(List.of(file), this.viewModel.getRecentFiles());
    }

    @Test
    void aReopenedCounterCanBeEditedWithUndoAndStillCounts() {
        this.counter.draw(2);
        saveAndReopen();
        final var saved = this.board.project();

        this.board.selectAll();
        this.board.deleteSelection();
        assertTrue(this.board.editor().circuit().components().isEmpty());
        assertTrue(this.viewModel.dirtyProperty().get());
        this.board.undo();
        assertEquals(saved, this.board.project());
        assertFalse(this.viewModel.dirtyProperty().get());
        this.board.redo();
        assertTrue(this.board.editor().circuit().components().isEmpty());
        this.board.undo();

        this.board.toggleRunning();
        final var start = this.counter.count();
        this.counter.pulse();
        assertEquals((start + 1) % 4, this.counter.count());
    }

    @Test
    void theSelectedGatesOfTheCounterBecomeASubCircuit() {
        extractCounter();
        final var main = this.board.editor().circuit();
        assertEquals(4, main.components().size());
        final var instance = main.component("x1").orElseThrow();
        assertEquals("counter-2-bit", instance.type());
        final var inside = this.board.project().circuit("counter-2-bit").orElseThrow();
        assertEquals("Counter 2 bit", inside.name());
        assertEquals(1, inside.inputPins().size());
        assertEquals(2, inside.outputPins().size());
        assertEquals(List.of(new HierarchyViewModel.ProjectCircuit("counter-2-bit", "Counter 2 bit")),
                this.viewModel.hierarchy().getProjectCircuits());
    }

    @Test
    void aGlassBoxShowsTheInsideOfTheRunningCounter() {
        extractCounter();
        this.board.doubleClicked(10, 1, false);
        assertEquals(List.of("x1"), this.board.openGlassBoxes());
        this.board.toggleRunning();
        final var start = this.counter.count();
        for (var pulse = 1; pulse <= 3; pulse++) {
            this.counter.pulse();
            assertEquals((start + pulse) % 4, this.counter.count());
            // inside the glass box, the output of the first flip-flop drives the first LED
            assertEquals(this.board.value(Endpoint.parse("d1.A")),
                    this.board.value("x1/", Endpoint.parse("u10.Y")));
        }
    }

    @Test
    void ctrlDoubleClickOpensAnInstanceInATabWithTheValuesOfThatInstance() {
        extractCounter();
        this.board.toggleRunning();
        this.counter.pulse();
        final var lowBit = this.board.value(Endpoint.parse("d1.A"));
        this.board.doubleClicked(10, 1, true);
        assertEquals(COUNTER_TAB, this.board.location());
        assertEquals(List.of(MAIN, COUNTER_TAB), this.viewModel.hierarchy().getTabs());
        assertEquals(List.of("Main circuit", "X1 · Counter 2 bit"),
                this.viewModel.hierarchy().getBreadcrumbs().stream().map(HierarchyViewModel.Crumb::label).toList());
        assertEquals(lowBit, this.board.value(Endpoint.parse("u10.Y")));

        this.viewModel.hierarchy().open(MAIN);
        this.counter.pulse();
        this.viewModel.hierarchy().open(COUNTER_TAB);
        assertNotEquals(lowBit, this.board.value(Endpoint.parse("u10.Y")));
    }

    @Test
    void undoTakesTheSubCircuitBackAndClosesItsTab() {
        this.counter.draw(2);
        final var drawn = this.board.project();
        extractDrawnCounter();
        final var extracted = this.board.project();
        this.viewModel.hierarchy().open(COUNTER_TAB);
        assertEquals(List.of(MAIN, COUNTER_TAB), this.viewModel.hierarchy().getTabs());

        this.board.undo();
        assertEquals(drawn, this.board.project());
        assertEquals(MAIN, this.board.location());
        assertEquals(List.of(MAIN), this.viewModel.hierarchy().getTabs());
        this.board.redo();
        assertEquals(extracted, this.board.project());
    }

    @Test
    void theHierarchyIsTheSameAfterSavingAndOpening() {
        extractCounter();
        final var extracted = this.board.project();
        saveAndReopen();
        assertEquals(extracted, this.board.project());
        assertEquals(1, this.viewModel.hierarchy().treeProperty().get().children().size());
    }

    /// Draws the counter and makes its gates a sub-circuit.
    private void extractCounter() {
        this.counter.draw(2);
        extractDrawnCounter();
    }

    /// Selects the 22 gates of the counter with a rubber band and makes them a sub-circuit.
    private void extractDrawnCounter() {
        this.board.pressed(7, -2, false);
        this.board.dragged(95, 17);
        this.board.released(95, 17);
        this.dialogs.names.add("Counter 2 bit");
        this.viewModel.extractSelection();
    }

    private void saveAndReopen() {
        final var file = this.folder.resolve("counter.nandscape");
        this.dialogs.files.add(file);
        assertTrue(this.viewModel.saveAs());
        this.dialogs.files.add(file);
        this.viewModel.open();
    }

    /// The milestone: the example "Counter with display" counts from 0 to 9 and starts again.
    @Test
    void theExampleCounterWithDisplayCountsFromZeroToNine() {
        this.viewModel.openExample("counter-with-display");
        // segments a to g of the digits 0 to 9
        final var digits = List.of("1111110", "0110000", "1101101", "1111001", "0110011", "1011011", "1011111",
                "1110000", "1111111", "1111011");
        var steps = 0;
        while (!digits.getFirst().equals(segments())) {
            this.board.step();
            steps++;
            assertTrue(steps < 40, "the counter never shows 0");
        }
        for (var count = 0; count < 20; count++) {
            assertEquals(digits.get(count % 10), segments(), "count " + count);
            // the counter counts on the falling edge of the clock
            this.board.step();
            this.board.step();
        }
    }

    @Test
    void examplesOpenAsUntitledProjectsWithTranslatedNames() {
        this.viewModel.openExample("nor-latch");
        assertEquals("NOR latch", this.board.project().mainCircuit().orElseThrow().name());
        assertFalse(this.viewModel.dirtyProperty().get());
        assertNotEquals(Messages.format("status.noSimulation"),
                this.board.simulationStatusProperty().get());
        this.viewModel.openExample("adder-with-switches");
        assertNotEquals(Messages.format("status.noSimulation"),
                this.board.simulationStatusProperty().get());
    }

    @Test
    void libraryCircuitsAreReadOnlyUntilTheyAreCopiedIntoTheProject() {
        final var hierarchy = this.viewModel.hierarchy();
        final var first = this.board.place("lib:half-adder", 0, 0).orElseThrow();
        final var second = this.board.place("lib:half-adder", 0, 20).orElseThrow();
        assertTrue(this.board.openSelection());
        final var inLibrary = MAIN.child(second, "lib:half-adder");
        assertEquals(inLibrary, this.board.location());
        assertEquals(second.toUpperCase(Locale.ROOT) + " · Half adder", hierarchy.title(inLibrary));
        assertTrue(this.board.isReadOnly());
        assertFalse(this.board.properties().editableProperty().get());

        final var before = this.board.project();
        assertTrue(this.board.place("and", 30, 30).isEmpty());
        assertEquals(Messages.format("status.readOnly"), this.board.hintProperty().get());
        assertEquals(before, this.board.project());

        assertEquals(Optional.of("half-adder"), this.board.copyIntoProject());
        final var copied = MAIN.child(second, "half-adder");
        assertEquals(copied, this.board.location());
        assertFalse(this.board.isReadOnly());
        assertTrue(this.board.properties().editableProperty().get());
        assertFalse(hierarchy.getTabs().contains(inLibrary));
        assertEquals("Half adder", this.board.project().circuit("half-adder").orElseThrow().name());
        assertTrue(this.board.place("and", 30, 30).isPresent());
        final var main = this.board.editorOn("main").circuit();
        assertEquals("lib:half-adder", main.component(first).orElseThrow().type());
        assertEquals("half-adder", main.component(second).orElseThrow().type());
    }

    @Test
    void theSelectedLibraryInstanceCanBeCopiedIntoTheProject() {
        this.board.place("and", 20, 0);
        assertTrue(this.board.copyIntoProject().isEmpty());
        assertEquals(Messages.format("status.nothingToCopy"), this.board.hintProperty().get());

        final var id = this.board.place("lib:d-latch", 0, 0).orElseThrow();
        assertEquals(Optional.of("d-latch"), this.board.copyIntoProject());
        assertEquals(MAIN.child(id, "d-latch"), this.board.location());
        this.board.undo();
        assertEquals("lib:d-latch",
                this.board.project().mainCircuit().orElseThrow().component(id).orElseThrow().type());
        assertTrue(this.board.project().circuit("d-latch").isEmpty());
    }

    private String segments() {
        final var text = new StringBuilder();
        for (final var segment : List.of("a", "b", "c", "d", "e", "f", "g")) {
            text.append(this.board.value(Endpoint.parse("ds1." + segment)) == Logic.ONE ? '1' : '0');
        }
        return text.toString();
    }

    @Test
    void theSeedCanBeEnteredOrDrawnAndANewProjectStartsWithOne() {
        assertEquals(1, this.board.seedProperty().get());
        this.dialogs.seeds.add(42L);
        this.viewModel.askSeed();
        assertEquals(42, this.board.seedProperty().get());
        this.viewModel.askSeed();
        assertEquals(42, this.board.seedProperty().get());

        this.board.restart();
        assertTrue(this.board.seedProperty().get() >= 1);
        this.viewModel.newProject();
        assertEquals(1, this.board.seedProperty().get());
    }

    @Test
    void inSlowMotionAChangeTakesItsTimeAndKeepsTheSpeedAfterEditing() {
        this.board.speedProperty().set(1L);
        final var source = this.board.place("switch", 0, 0).orElseThrow();
        final var gate = this.board.place("not", 10, 0).orElseThrow();
        final var led = this.board.place("led", 20, 0).orElseThrow();
        this.board.connect(Endpoint.parse(source + ".Y"), Endpoint.parse(gate + ".A"));
        this.board.connect(Endpoint.parse(gate + ".Y"), Endpoint.parse(led + ".A"));
        this.board.toggleRunning();
        assertEquals(Logic.ONE, this.board.value(Endpoint.parse(led + ".A")));

        this.board.pressed(1, 1, false);
        this.board.released(1, 1);
        this.clock.addAndGet(500_000_000L);
        this.board.frame();
        assertEquals(Logic.ONE, this.board.value(Endpoint.parse(led + ".A")));
        this.clock.addAndGet(100_000_000_000L);
        this.board.frame();
        assertEquals(Logic.ZERO, this.board.value(Endpoint.parse(led + ".A")));
    }

    @Test
    void theMainCircuitOfANewProjectIsNamedInTheLanguageOfTheUserInterface() {
        assertEquals("Main circuit", this.board.project().mainCircuit().orElseThrow().name());
        this.viewModel.newProject();
        assertEquals("Main circuit", this.board.project().mainCircuit().orElseThrow().name());
    }

    @Test
    void newCircuitsOpenWithoutInstanceAndCannotContainThemselves() {
        this.dialogs.names.add("Half adder");
        this.viewModel.newCircuit();
        final var location = Location.withoutInstance("half-adder");
        assertEquals(location, this.board.location());
        assertEquals(List.of(MAIN, location), this.viewModel.hierarchy().getTabs());
        assertEquals("Half adder", this.viewModel.hierarchy().title(location));

        // without an instance there are no values, and switches cannot be operated
        this.board.place("switch", 0, 0);
        this.board.toggleRunning();
        this.board.pressed(1, 1, false);
        assertEquals(Logic.ZERO, this.board.value(Endpoint.parse("sw1.Y")));
        this.board.released(1, 1);
        this.board.toggleRunning();

        assertTrue(this.board.place("half-adder", 10, 0).isEmpty());
        assertEquals(Messages.format("status.containsItself"), this.board.hintProperty().get());

        this.viewModel.hierarchy().close(location);
        assertEquals(MAIN, this.board.location());
        assertTrue(this.board.place("half-adder", 10, 0).isPresent());
        assertEquals(1, this.viewModel.hierarchy().treeProperty().get().children().size());

        // a cancelled name changes nothing
        final var before = this.board.project();
        this.viewModel.newCircuit();
        assertEquals(before, this.board.project());
    }

    @Test
    void unsavedChangesAreSavedDiscardedOrKept() {
        this.board.place("nand", 0, 0);

        this.dialogs.answers.add(Dialogs.Answer.CANCEL);
        this.viewModel.newProject();
        assertEquals(1, this.board.editor().circuit().components().size());

        this.dialogs.answers.add(Dialogs.Answer.SAVE);
        this.dialogs.files.add(this.folder.resolve("gate.nandscape"));
        this.viewModel.newProject();
        assertTrue(Files.exists(this.folder.resolve("gate.nandscape")));
        assertTrue(this.board.editor().circuit().components().isEmpty());

        this.board.place("nor", 0, 0);
        this.dialogs.answers.add(Dialogs.Answer.DISCARD);
        assertTrue(this.viewModel.confirmClose());
        assertEquals(List.of("Untitled", "Untitled", "Untitled"), this.dialogs.asked);
    }

    @Test
    void damagedFilesAreReported() throws Exception {
        final var file = this.folder.resolve("broken.nandscape");
        Files.writeString(file, "<nandscape version=\"9\" main=\"m\"/>");
        this.dialogs.files.add(file);
        this.viewModel.open();
        assertEquals(List.of("broken.nandscape cannot be opened, line 1: The file has format version 9, which "
                + "needs a newer version of nandscape."), this.dialogs.errors);

        this.viewModel.getRecentFiles().add(this.folder.resolve("gone.nandscape"));
        this.viewModel.openRecent(this.folder.resolve("gone.nandscape"));
        assertEquals(2, this.dialogs.errors.size());
        assertTrue(this.viewModel.getRecentFiles().isEmpty());
    }

    @Test
    void copiedPartsArePastedWithNewIdsAndTheirWires() {
        this.board.place("switch", 0, 0);
        this.board.place("led", 8, 0);
        this.board.connect(Endpoint.parse("sw1.Y"), Endpoint.parse("d1.A"));
        this.board.selectAll();

        this.viewModel.copy();
        this.viewModel.paste();
        final var circuit = this.board.editor().circuit();
        assertEquals(4, circuit.components().size());
        assertEquals(2, circuit.wires().size());
        final var pasted = circuit.component("sw2").orElseThrow();
        assertEquals(4, pasted.x());
        assertTrue(this.board.isSelected("sw2"));
        assertTrue(this.board.isSelected("d2"));
        assertFalse(this.board.isSelected("sw1"));

        this.viewModel.cut();
        assertEquals(2, this.board.editor().circuit().components().size());
        this.viewModel.paste();
        assertEquals(4, this.board.editor().circuit().components().size());
        this.board.undo();
        this.board.undo();
        assertEquals(4, this.board.editor().circuit().components().size());
    }

    @Test
    void instancesOfSubCircuitsArePastedUnlessACircuitWouldContainItself() {
        this.board.place("not", 10, 0);
        this.board.selectAll();
        this.dialogs.names.add("Inverter");
        this.viewModel.extractSelection();
        this.board.selectAll();
        this.viewModel.copy();

        this.viewModel.paste();
        assertEquals(List.of("inverter", "inverter"),
                this.board.editor().circuit().components().stream().map(Component::type).toList());

        // inside the inverter, an inverter would contain itself
        this.board.open(Location.withoutInstance("inverter"));
        this.viewModel.paste();
        assertEquals(Messages.format("status.containsItself"), this.board.hintProperty().get());
        assertEquals(1, this.board.editor().circuit().components().size());

        // a new project does not have the inverter
        this.dialogs.answers.add(Dialogs.Answer.DISCARD);
        this.viewModel.newProject();
        this.viewModel.paste();
        assertEquals(Messages.format("status.unknownCircuit"), this.board.hintProperty().get());
        assertTrue(this.board.editor().circuit().components().isEmpty());
    }

    @Test
    void savingReplacesTheFileAndLeavesNothingElseBehind() throws Exception {
        final var file = this.folder.resolve("project.nandscape");
        Files.writeString(file, "old");
        this.board.place("led", 0, 0);
        this.dialogs.files.add(file);
        assertTrue(this.viewModel.saveAs());
        assertTrue(Files.readString(file).contains("type=\"led\""));
        try (var files = Files.list(this.folder)) {
            assertEquals(List.of(file), files.toList());
        }
    }

    @Test
    void foreignTextIsNotPasted() {
        final var clipboard = TextClipboard.inMemory();
        clipboard.setText("hello");
        this.viewModel.setClipboard(clipboard);
        this.viewModel.paste();
        assertTrue(this.board.editor().circuit().components().isEmpty());
        assertNotEquals(Optional.empty(), clipboard.getText());
    }

    /// Draws a ripple counter from NAND gates with commands of the board, as the user would with the mouse: per
    /// bit a master-slave T flip-flop of eleven gates. A button is the clock, an LED shows each bit.
    private static final class CounterDrawing {

        private static final long MILLISECOND = 1_000_000L;

        private final BoardViewModel board;
        private final AtomicLong clock;

        CounterDrawing(final BoardViewModel board, final AtomicLong clock) {
            this.board = board;
            this.clock = clock;
        }

        void draw(final int bits) {
            final var button = place("button", 0, 22);
            var clock = button + ".Y";
            for (var bit = 0; bit < bits; bit++) {
                final var x = 8 + 44 * bit;
                final var output = drawFlipFlop(x, clock);
                final var led = place("led", x, 22);
                wire(output, led + ".A");
                clock = output;
            }
        }

        /// Draws a T flip-flop: a master latch that follows the inverted output while the clock is 1, and a slave
        /// latch that takes over from the master while it is 0.
        ///
        /// @return the pin of its output
        private String drawFlipFlop(final int x, final String clock) {
            final var gates = new ArrayList<String>();
            for (var index = 0; index < 11; index++) {
                gates.add(place(index < 2 || index == 6 ? "not" : "nand", x + 10 * (index % 4), 6 * (index / 4)));
            }
            final var notClock = gates.get(0);
            final var master = gates.subList(1, 6);
            final var slave = gates.subList(6, 11);
            wire(clock, notClock + ".A");
            wireLatch(master, clock);
            wireLatch(slave, notClock + ".Y");
            final var masterOutput = master.get(3) + ".Y";
            wire(masterOutput, slave.get(0) + ".A");
            wire(masterOutput, slave.get(1) + ".A");
            final var invertedOutput = slave.get(4) + ".Y";
            wire(invertedOutput, master.get(0) + ".A");
            wire(invertedOutput, master.get(1) + ".A");
            return slave.get(3) + ".Y";
        }

        /// Wires the inside of a D latch.
        ///
        /// @param gates  the inverter of the data, the two gates that set and reset, and the two that hold the value
        /// @param enable the pin that lets the latch follow its data
        private void wireLatch(final List<String> gates, final String enable) {
            final var notData = gates.get(0);
            final var set = gates.get(1);
            final var reset = gates.get(2);
            final var output = gates.get(3);
            final var notOutput = gates.get(4);
            wire(enable, set + ".B");
            wire(enable, reset + ".B");
            wire(notData + ".Y", reset + ".A");
            wire(set + ".Y", output + ".A");
            wire(notOutput + ".Y", output + ".B");
            wire(reset + ".Y", notOutput + ".A");
            wire(output + ".Y", notOutput + ".B");
        }

        int count() {
            return (this.board.value(Endpoint.parse("d2.A")) == Logic.ONE ? 2 : 0)
                    + (this.board.value(Endpoint.parse("d1.A")) == Logic.ONE ? 1 : 0);
        }

        void pulse() {
            this.board.pressed(1.5, 23, false);
            advance();
            this.board.released(1.5, 23);
            advance();
        }

        private void advance() {
            this.clock.addAndGet(MILLISECOND);
            this.board.frame();
        }

        private String place(final String type, final int x, final int y) {
            return this.board.place(type, x, y).orElseThrow(() -> new AssertionError(type + " at " + x + "," + y));
        }

        private void wire(final String from, final String to) {
            assertEquals(Editor.Outcome.DONE,
                    this.board.connect(Endpoint.parse(from), Endpoint.parse(to)), from + " → " + to);
        }
    }

    /// Dialogs that answer from queues and record what they were asked.
    private static final class FakeDialogs implements Dialogs {

        private final Deque<Path> files = new ArrayDeque<>();
        private final Deque<Answer> answers = new ArrayDeque<>();
        private final List<String> asked = new ArrayList<>();
        private final List<String> errors = new ArrayList<>();
        private final Deque<String> names = new ArrayDeque<>();
        private final Deque<Long> seeds = new ArrayDeque<>();

        @Override
        public Optional<Path> chooseFileToOpen() {
            return Optional.ofNullable(this.files.poll());
        }

        @Override
        public Optional<Path> chooseFileToSave(final String suggestedName) {
            return Optional.ofNullable(this.files.poll());
        }

        @Override
        public Answer askToSave(final String name) {
            this.asked.add(name);
            return this.answers.remove();
        }

        @Override
        public Optional<String> askCircuitName(final String suggested) {
            return Optional.ofNullable(this.names.poll());
        }

        @Override
        public Optional<Long> askSeed(final long current) {
            return Optional.ofNullable(this.seeds.poll());
        }

        @Override
        public void showError(final String message) {
            this.errors.add(message);
        }
    }
}
