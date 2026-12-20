package name.ulbricht.nandscape.view;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import name.ulbricht.nandscape.io.ProjectReader;
import name.ulbricht.nandscape.model.Endpoint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/// Tests the tabs, the tree and the breadcrumbs with the counter of `counter.nandscape`: the main circuit holds a
/// counter `x1`, which holds the flip-flops `x1` and `x2`.
class HierarchyViewModelTest {

    private static final Location MAIN = Location.main("main");
    private static final Location COUNTER = MAIN.child("x1", "counter");
    private static final Location SECOND_FLIP_FLOP = COUNTER.child("x2", "tff");

    private static Locale defaultLocale;

    private final BoardViewModel board = new BoardViewModel(() -> 0L);
    private final HierarchyViewModel hierarchy = new HierarchyViewModel(this.board);

    @BeforeAll
    static void useEnglish() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterAll
    static void restoreLocale() {
        Locale.setDefault(defaultLocale);
    }

    HierarchyViewModelTest() throws Exception {
        try (var input = HierarchyViewModelTest.class.getResourceAsStream("counter.nandscape")) {
            this.board.setProject(new ProjectReader().read(input));
        }
    }

    @Test
    void theTreeShowsEveryInstance() {
        final var root = this.hierarchy.treeProperty().get();
        assertEquals("Counter demo", root.label());
        assertEquals(MAIN, root.location());
        final var counter = root.children().getFirst();
        assertEquals("X1 · Counter 2 bit", counter.label());
        assertEquals(COUNTER, counter.location());
        assertEquals(List.of("X1 · T flip-flop", "X2 · T flip-flop"),
                counter.children().stream().map(HierarchyViewModel.Node::label).toList());
        assertEquals(List.of(new HierarchyViewModel.ProjectCircuit("counter", "Counter 2 bit"),
                new HierarchyViewModel.ProjectCircuit("tff", "T flip-flop")), this.hierarchy.getProjectCircuits());
    }

    @Test
    void tabsAndBreadcrumbsFollowTheBoard() {
        assertEquals(List.of(MAIN), this.hierarchy.getTabs());
        this.hierarchy.open(SECOND_FLIP_FLOP);
        assertEquals(SECOND_FLIP_FLOP, this.board.location());
        assertEquals(SECOND_FLIP_FLOP, this.hierarchy.currentProperty().get());
        assertEquals(List.of(MAIN, SECOND_FLIP_FLOP), this.hierarchy.getTabs());
        assertEquals(List.of(new HierarchyViewModel.Crumb("Counter demo", MAIN),
                new HierarchyViewModel.Crumb("X1 · Counter 2 bit", COUNTER),
                new HierarchyViewModel.Crumb("X2 · T flip-flop", SECOND_FLIP_FLOP)), this.hierarchy.getBreadcrumbs());

        this.hierarchy.open(COUNTER);
        this.hierarchy.open(SECOND_FLIP_FLOP);
        assertEquals(List.of(MAIN, SECOND_FLIP_FLOP, COUNTER), this.hierarchy.getTabs());

        this.hierarchy.close(SECOND_FLIP_FLOP);
        assertEquals(List.of(MAIN, COUNTER), this.hierarchy.getTabs());
        assertEquals(MAIN, this.board.location());
        this.hierarchy.close(MAIN);
        assertEquals(List.of(MAIN, COUNTER), this.hierarchy.getTabs());
    }

    @Test
    void locationsThatDoNotExistAreNotOpened() {
        this.hierarchy.open(MAIN.child("x9", "counter"));
        this.hierarchy.open(MAIN.child("x1", "tff"));
        this.hierarchy.open(Location.withoutInstance("nothing"));
        assertEquals(List.of(MAIN), this.hierarchy.getTabs());
        assertEquals(MAIN, this.board.location());
    }

    @Test
    void aGlassBoxShowsTheValuesOfItsInstance() {
        this.board.doubleClicked(12, 3, false);
        assertEquals(List.of("x1"), this.board.openGlassBoxes());
        this.board.toggleRunning();
        assertEquals(this.board.value(new Endpoint.PinEnd("d2", "A")),
                this.board.value("x1/", new Endpoint.PinEnd("q0", "A")));
        this.board.doubleClicked(12, 3, false);
        assertTrue(this.board.openGlassBoxes().isEmpty());
        this.board.toggleRunning();
    }

    @Test
    void locationsKnowTheirPrefix() {
        assertEquals("", MAIN.prefix());
        assertEquals("x1/x2/", SECOND_FLIP_FLOP.prefix());
        assertEquals(Optional.of(List.of("x1", "x2")), SECOND_FLIP_FLOP.path());
        final var withoutInstance = Location.withoutInstance("tff");
        assertFalse(withoutInstance.hasValues());
        assertEquals("", withoutInstance.prefix());
        assertEquals(Location.withoutInstance("tff"), Location.withoutInstance("counter").child("x1", "tff"));
    }
}
