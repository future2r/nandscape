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

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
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
class MainViewModelTest {

    private static Locale defaultLocale;

    @TempDir
    private Path folder;

    private final FakeDialogs dialogs = new FakeDialogs();
    private final AtomicLong clock = new AtomicLong(1_000_000_000L);
    private final MainViewModel viewModel = new MainViewModel(this.clock::get);

    @BeforeAll
    static void useEnglish() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterAll
    static void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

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

    /// The milestone: a counter is built, saved, opened again and edited with undo.
    @Test
    void counterCanBeBuiltSavedReopenedAndEditedWithUndo() throws Exception {
        final var board = this.viewModel.board();
        new CounterDrawing(board, this.clock).draw(2);
        assertTrue(this.viewModel.dirtyProperty().get());
        assertEquals("Untitled* – nandscape", this.viewModel.titleProperty().get());

        // it counts
        board.toggleRunning();
        final var counter = new CounterDrawing(board, this.clock);
        final var start = counter.count();
        for (var pulse = 1; pulse <= 3; pulse++) {
            counter.pulse();
            assertEquals((start + pulse) % 4, counter.count());
        }
        board.toggleRunning();

        // saved under a name without extension: it gets one
        final var file = this.folder.resolve("counter.nandscape");
        this.dialogs.files.add(this.folder.resolve("counter"));
        assertTrue(this.viewModel.save());
        assertTrue(Files.exists(file));
        assertFalse(this.viewModel.dirtyProperty().get());
        assertEquals("counter – nandscape", this.viewModel.titleProperty().get());
        final var saved = board.project();

        this.viewModel.newProject();
        assertTrue(board.editor().circuit().components().isEmpty());

        this.dialogs.files.add(file);
        this.viewModel.open();
        assertEquals(saved, board.project());
        assertEquals(Optional.of(file), this.viewModel.file());
        assertEquals(List.of(file), this.viewModel.getRecentFiles());

        // edit, undo, redo
        board.selectAll();
        board.deleteSelection();
        assertTrue(board.editor().circuit().components().isEmpty());
        assertTrue(this.viewModel.dirtyProperty().get());
        board.undo();
        assertEquals(saved, board.project());
        assertFalse(this.viewModel.dirtyProperty().get());
        board.redo();
        assertTrue(board.editor().circuit().components().isEmpty());
        board.undo();

        // the reopened counter still counts
        board.toggleRunning();
        final var again = counter.count();
        counter.pulse();
        assertEquals((again + 1) % 4, counter.count());
    }

    /// The milestone of M5: a counter becomes a sub-circuit and is opened as a glass box while the simulation runs.
    @Test
    void counterAsSubCircuitIsOpenedAsGlassBoxWhileRunning() throws Exception {
        final var board = this.viewModel.board();
        final var counter = new CounterDrawing(board, this.clock);
        counter.draw(2);
        final var drawn = board.project();

        // select the 22 gates with a rubber band and make them a sub-circuit
        board.pressed(7, -2, false);
        board.dragged(95, 17);
        board.released(95, 17);
        this.dialogs.names.add("Counter 2 bit");
        this.viewModel.extractSelection();
        final var main = board.editor().circuit();
        assertEquals(4, main.components().size());
        final var instance = main.component("x1").orElseThrow();
        assertEquals("counter-2-bit", instance.type());
        final var inside = board.project().circuit("counter-2-bit").orElseThrow();
        assertEquals("Counter 2 bit", inside.name());
        assertEquals(1, inside.inputPins().size());
        assertEquals(2, inside.outputPins().size());
        assertEquals(List.of(new HierarchyViewModel.ProjectCircuit("counter-2-bit", "Counter 2 bit")),
                this.viewModel.hierarchy().getProjectCircuits());

        // the counter still counts, now with its glass box open
        board.doubleClicked(10, 1, false);
        assertEquals(List.of("x1"), board.openGlassBoxes());
        board.toggleRunning();
        final var start = counter.count();
        for (var pulse = 1; pulse <= 3; pulse++) {
            counter.pulse();
            assertEquals((start + pulse) % 4, counter.count());
            // inside the glass box, the output of the first flip-flop drives the first LED
            assertEquals(board.value(Endpoint.parse("d1.A")), board.value("x1/", Endpoint.parse("u10.Y")));
        }

        // Ctrl+double-click opens the instance in a tab, with the values of that instance
        final var lowBit = board.value(Endpoint.parse("d1.A"));
        board.doubleClicked(10, 1, true);
        final var tab = Location.main("main").child("x1", "counter-2-bit");
        assertEquals(tab, board.location());
        assertEquals(List.of(Location.main("main"), tab), this.viewModel.hierarchy().getTabs());
        assertEquals(List.of("Main circuit", "X1 · Counter 2 bit"),
                this.viewModel.hierarchy().getBreadcrumbs().stream().map(HierarchyViewModel.Crumb::label).toList());
        assertEquals(lowBit, board.value(Endpoint.parse("u10.Y")));
        this.viewModel.hierarchy().open(Location.main("main"));
        counter.pulse();
        this.viewModel.hierarchy().open(tab);
        assertNotEquals(lowBit, board.value(Endpoint.parse("u10.Y")));
        board.toggleRunning();

        // undo brings back the flat counter and closes the tab of the circuit that is gone; redo makes it again
        final var extracted = board.project();
        board.undo();
        assertEquals(drawn, board.project());
        assertEquals(Location.main("main"), board.location());
        assertEquals(List.of(Location.main("main")), this.viewModel.hierarchy().getTabs());
        board.redo();
        assertEquals(extracted, board.project());

        // saved and opened again, the hierarchy is the same
        final var file = this.folder.resolve("counter.nandscape");
        this.dialogs.files.add(file);
        assertTrue(this.viewModel.saveAs());
        this.dialogs.files.add(file);
        this.viewModel.open();
        assertEquals(extracted, board.project());
        assertEquals(1, this.viewModel.hierarchy().treeProperty().get().children().size());
    }

    /// The milestone: the example "Counter with display" counts from 0 to 9 and starts again.
    @Test
    void theExampleCounterWithDisplayCountsFromZeroToNine() {
        this.viewModel.openExample("counter-with-display");
        final var board = this.viewModel.board();
        // segments a to g of the digits 0 to 9
        final var digits = List.of("1111110", "0110000", "1101101", "1111001", "0110011", "1011011", "1011111",
                "1110000", "1111111", "1111011");
        var steps = 0;
        while (!digits.getFirst().equals(segments(board))) {
            board.step();
            steps++;
            assertTrue(steps < 40, "the counter never shows 0");
        }
        for (var count = 0; count < 20; count++) {
            assertEquals(digits.get(count % 10), segments(board), "count " + count);
            // the counter counts on the falling edge of the clock
            board.step();
            board.step();
        }
    }

    @Test
    void examplesOpenAsUntitledProjectsWithTranslatedNames() {
        this.viewModel.openExample("nor-latch");
        assertEquals("NOR latch", this.viewModel.board().project().mainCircuit().orElseThrow().name());
        assertFalse(this.viewModel.dirtyProperty().get());
        assertNotEquals(Messages.format("status.noSimulation"),
                this.viewModel.board().simulationStatusProperty().get());
        this.viewModel.openExample("adder-with-switches");
        assertNotEquals(Messages.format("status.noSimulation"),
                this.viewModel.board().simulationStatusProperty().get());
    }

    @Test
    void libraryCircuitsAreReadOnlyUntilTheyAreCopiedIntoTheProject() {
        final var board = this.viewModel.board();
        final var hierarchy = this.viewModel.hierarchy();
        final var first = board.place("lib:half-adder", 0, 0).orElseThrow();
        final var second = board.place("lib:half-adder", 0, 20).orElseThrow();
        assertTrue(board.openSelection());
        final var inLibrary = Location.main("main").child(second, "lib:half-adder");
        assertEquals(inLibrary, board.location());
        assertEquals(second.toUpperCase(Locale.ROOT) + " · Half adder", hierarchy.title(inLibrary));
        assertTrue(board.isReadOnly());
        assertFalse(board.properties().editableProperty().get());

        final var before = board.project();
        assertTrue(board.place("and", 30, 30).isEmpty());
        assertEquals(Messages.format("status.readOnly"), board.hintProperty().get());
        assertEquals(before, board.project());

        assertEquals(Optional.of("half-adder"), board.copyIntoProject());
        final var copied = Location.main("main").child(second, "half-adder");
        assertEquals(copied, board.location());
        assertFalse(board.isReadOnly());
        assertTrue(board.properties().editableProperty().get());
        assertFalse(hierarchy.getTabs().contains(inLibrary));
        assertEquals("Half adder", board.project().circuit("half-adder").orElseThrow().name());
        assertTrue(board.place("and", 30, 30).isPresent());
        final var main = board.editorOn("main").circuit();
        assertEquals("lib:half-adder", main.component(first).orElseThrow().type());
        assertEquals("half-adder", main.component(second).orElseThrow().type());
    }

    @Test
    void theSelectedLibraryInstanceCanBeCopiedIntoTheProject() {
        final var board = this.viewModel.board();
        board.place("and", 20, 0);
        assertTrue(board.copyIntoProject().isEmpty());
        assertEquals(Messages.format("status.nothingToCopy"), board.hintProperty().get());

        final var id = board.place("lib:d-latch", 0, 0).orElseThrow();
        assertEquals(Optional.of("d-latch"), board.copyIntoProject());
        assertEquals(Location.main("main").child(id, "d-latch"), board.location());
        board.undo();
        assertEquals("lib:d-latch", board.project().mainCircuit().orElseThrow().component(id).orElseThrow().type());
        assertTrue(board.project().circuit("d-latch").isEmpty());
    }

    private static String segments(final BoardViewModel board) {
        final var text = new StringBuilder();
        for (final var segment : List.of("a", "b", "c", "d", "e", "f", "g")) {
            text.append(board.value(Endpoint.parse("ds1." + segment)) == Logic.ONE ? '1' : '0');
        }
        return text.toString();
    }

    @Test
    void theSeedCanBeEnteredOrDrawnAndANewProjectStartsWithOne() {
        final var board = this.viewModel.board();
        assertEquals(1, board.seedProperty().get());
        this.dialogs.seeds.add(42L);
        this.viewModel.askSeed();
        assertEquals(42, board.seedProperty().get());
        this.viewModel.askSeed();
        assertEquals(42, board.seedProperty().get());

        board.restart();
        assertTrue(board.seedProperty().get() >= 1);
        this.viewModel.newProject();
        assertEquals(1, board.seedProperty().get());
    }

    @Test
    void inSlowMotionAChangeTakesItsTimeAndKeepsTheSpeedAfterEditing() {
        final var board = this.viewModel.board();
        board.speedProperty().set(1L);
        final var source = board.place("switch", 0, 0).orElseThrow();
        final var gate = board.place("not", 10, 0).orElseThrow();
        final var led = board.place("led", 20, 0).orElseThrow();
        board.connect(Endpoint.parse(source + ".Y"), Endpoint.parse(gate + ".A"));
        board.connect(Endpoint.parse(gate + ".Y"), Endpoint.parse(led + ".A"));
        board.toggleRunning();
        assertEquals(Logic.ONE, board.value(Endpoint.parse(led + ".A")));

        board.pressed(1, 1, false);
        board.released(1, 1);
        this.clock.addAndGet(500_000_000L);
        board.frame();
        assertEquals(Logic.ONE, board.value(Endpoint.parse(led + ".A")));
        this.clock.addAndGet(100_000_000_000L);
        board.frame();
        assertEquals(Logic.ZERO, board.value(Endpoint.parse(led + ".A")));
    }

    @Test
    void theMainCircuitOfANewProjectIsNamedInTheLanguageOfTheUserInterface() {
        assertEquals("Main circuit", this.viewModel.board().project().mainCircuit().orElseThrow().name());
        this.viewModel.newProject();
        assertEquals("Main circuit", this.viewModel.board().project().mainCircuit().orElseThrow().name());
    }

    @Test
    void newCircuitsOpenWithoutInstanceAndCannotContainThemselves() {
        final var board = this.viewModel.board();
        this.dialogs.names.add("Half adder");
        this.viewModel.newCircuit();
        final var location = Location.withoutInstance("half-adder");
        assertEquals(location, board.location());
        assertEquals(List.of(Location.main("main"), location), this.viewModel.hierarchy().getTabs());
        assertEquals("Half adder", this.viewModel.hierarchy().title(location));

        // without an instance there are no values, and switches cannot be operated
        board.place("switch", 0, 0);
        board.toggleRunning();
        board.pressed(1, 1, false);
        assertEquals(Logic.ZERO, board.value(Endpoint.parse("sw1.Y")));
        board.released(1, 1);
        board.toggleRunning();

        assertTrue(board.place("half-adder", 10, 0).isEmpty());
        assertEquals(Messages.format("status.containsItself"), board.hintProperty().get());

        this.viewModel.hierarchy().close(location);
        assertEquals(Location.main("main"), board.location());
        assertTrue(board.place("half-adder", 10, 0).isPresent());
        assertEquals(1, this.viewModel.hierarchy().treeProperty().get().children().size());

        // a cancelled name changes nothing
        final var before = board.project();
        this.viewModel.newCircuit();
        assertEquals(before, board.project());
    }

    @Test
    void unsavedChangesAreSavedDiscardedOrKept() {
        final var board = this.viewModel.board();
        board.place("nand", 0, 0);

        this.dialogs.answers.add(Dialogs.Answer.CANCEL);
        this.viewModel.newProject();
        assertEquals(1, board.editor().circuit().components().size());

        this.dialogs.answers.add(Dialogs.Answer.SAVE);
        this.dialogs.files.add(this.folder.resolve("gate.nandscape"));
        this.viewModel.newProject();
        assertTrue(Files.exists(this.folder.resolve("gate.nandscape")));
        assertTrue(board.editor().circuit().components().isEmpty());

        board.place("nor", 0, 0);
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
        final var board = this.viewModel.board();
        board.place("switch", 0, 0);
        board.place("led", 8, 0);
        board.connect(Endpoint.parse("sw1.Y"), Endpoint.parse("d1.A"));
        board.selectAll();

        this.viewModel.copy();
        this.viewModel.paste();
        final var circuit = board.editor().circuit();
        assertEquals(4, circuit.components().size());
        assertEquals(2, circuit.wires().size());
        final var pasted = circuit.component("sw2").orElseThrow();
        assertEquals(4, pasted.x());
        assertTrue(board.isSelected("sw2"));
        assertTrue(board.isSelected("d2"));
        assertFalse(board.isSelected("sw1"));

        this.viewModel.cut();
        assertEquals(2, board.editor().circuit().components().size());
        this.viewModel.paste();
        assertEquals(4, board.editor().circuit().components().size());
        board.undo();
        board.undo();
        assertEquals(4, board.editor().circuit().components().size());
    }

    @Test
    void instancesOfSubCircuitsArePastedUnlessACircuitWouldContainItself() {
        final var board = this.viewModel.board();
        board.place("not", 10, 0);
        board.selectAll();
        this.dialogs.names.add("Inverter");
        this.viewModel.extractSelection();
        board.selectAll();
        this.viewModel.copy();

        this.viewModel.paste();
        assertEquals(List.of("inverter", "inverter"),
                board.editor().circuit().components().stream().map(Component::type).toList());

        // inside the inverter, an inverter would contain itself
        board.open(Location.withoutInstance("inverter"));
        this.viewModel.paste();
        assertEquals(Messages.format("status.containsItself"), board.hintProperty().get());
        assertEquals(1, board.editor().circuit().components().size());

        // a new project does not have the inverter
        this.dialogs.answers.add(Dialogs.Answer.DISCARD);
        this.viewModel.newProject();
        this.viewModel.paste();
        assertEquals(Messages.format("status.unknownCircuit"), board.hintProperty().get());
        assertTrue(board.editor().circuit().components().isEmpty());
    }

    @Test
    void savingReplacesTheFileAndLeavesNothingElseBehind() throws Exception {
        final var file = this.folder.resolve("project.nandscape");
        Files.writeString(file, "old");
        this.viewModel.board().place("led", 0, 0);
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
        assertTrue(this.viewModel.board().editor().circuit().components().isEmpty());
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
                final var gates = new ArrayList<String>();
                for (var index = 0; index < 11; index++) {
                    gates.add(place(index < 2 || index == 6 ? "not" : "nand", x + 10 * (index % 4),
                            6 * (index / 4)));
                }
                final var inv = gates.get(0);
                final var mNot = gates.get(1);
                final var m1 = gates.get(2);
                final var m2 = gates.get(3);
                final var m3 = gates.get(4);
                final var m4 = gates.get(5);
                final var sNot = gates.get(6);
                final var s1 = gates.get(7);
                final var s2 = gates.get(8);
                final var s3 = gates.get(9);
                final var s4 = gates.get(10);
                wire(clock, inv + ".A");
                wire(clock, m1 + ".B");
                wire(clock, m2 + ".B");
                wire(s4 + ".Y", mNot + ".A");
                wire(s4 + ".Y", m1 + ".A");
                wire(mNot + ".Y", m2 + ".A");
                wire(m1 + ".Y", m3 + ".A");
                wire(m4 + ".Y", m3 + ".B");
                wire(m2 + ".Y", m4 + ".A");
                wire(m3 + ".Y", m4 + ".B");
                wire(m3 + ".Y", sNot + ".A");
                wire(m3 + ".Y", s1 + ".A");
                wire(sNot + ".Y", s2 + ".A");
                wire(inv + ".Y", s1 + ".B");
                wire(inv + ".Y", s2 + ".B");
                wire(s1 + ".Y", s3 + ".A");
                wire(s4 + ".Y", s3 + ".B");
                wire(s2 + ".Y", s4 + ".A");
                wire(s3 + ".Y", s4 + ".B");
                final var led = place("led", x, 22);
                wire(s3 + ".Y", led + ".A");
                clock = s3 + ".Y";
            }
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
