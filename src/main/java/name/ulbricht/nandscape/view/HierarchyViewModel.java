package name.ulbricht.nandscape.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import name.ulbricht.nandscape.Messages;
import name.ulbricht.nandscape.model.Circuit;
import name.ulbricht.nandscape.model.Project;

/// The navigation through the hierarchy: the tabs of the opened circuits, the hierarchy tree, the breadcrumbs and
/// the circuits of the project for the palette. It follows the board and needs no running JavaFX.
public final class HierarchyViewModel {

    /// How deep the tree goes at most; a project that contains itself cannot be compiled anyway.
    private static final int MAX_DEPTH = 16;

    /// A step in the breadcrumbs.
    ///
    /// @param label    the text
    /// @param location where the step leads
    public record Crumb(String label, Location location) {
    }

    /// A node of the hierarchy tree: a circuit or an instance.
    ///
    /// @param label    the text
    /// @param location what the node opens
    /// @param children the instances inside
    public record Node(String label, Location location, List<Node> children) {

        /// Copies the children.
        public Node {
            children = List.copyOf(children);
        }
    }

    /// A circuit of the project that can be placed as a sub-circuit.
    ///
    /// @param id   the id, which is the type of its instances
    /// @param name the name
    public record ProjectCircuit(String id, String name) {
    }

    private final BoardViewModel board;
    private final ObservableList<Location> tabs = FXCollections.observableArrayList();
    private final ReadOnlyObjectWrapper<Location> current = new ReadOnlyObjectWrapper<>(this, "current");
    private final ObservableList<Crumb> breadcrumbs = FXCollections.observableArrayList();
    private final ReadOnlyObjectWrapper<Node> tree = new ReadOnlyObjectWrapper<>(this, "tree");
    private final ObservableList<ProjectCircuit> projectCircuits = FXCollections.observableArrayList();
    private Project shownProject;
    private Location shownLocation;

    /// Creates the navigation of a board.
    ///
    /// @param board the board
    public HierarchyViewModel(final BoardViewModel board) {
        this.board = board;
        board.setOnOpen(this::open);
        board.revisionProperty().subscribe(this::update);
        update();
    }

    /// The opened circuits, one tab each; the first is the main circuit and cannot be closed.
    ///
    /// @return the observable list; the view only reads it
    public ObservableList<Location> getTabs() {
        return this.tabs;
    }

    /// The circuit the board shows.
    ///
    /// @return the observable location
    public ReadOnlyObjectProperty<Location> currentProperty() {
        return this.current.getReadOnlyProperty();
    }

    /// The path to the shown circuit, from the main circuit.
    ///
    /// @return the observable list; the view only reads it
    public ObservableList<Crumb> getBreadcrumbs() {
        return this.breadcrumbs;
    }

    /// The hierarchy of the project, starting at the main circuit.
    ///
    /// @return the observable root node
    public ReadOnlyObjectProperty<Node> treeProperty() {
        return this.tree.getReadOnlyProperty();
    }

    /// The circuits of the project that can be placed, all but the main circuit.
    ///
    /// @return the observable list; the view only reads it
    public ObservableList<ProjectCircuit> getProjectCircuits() {
        return this.projectCircuits;
    }

    /// Opens a circuit in its tab, which is added if it is not there yet.
    ///
    /// @param location the circuit and the path to it
    public void open(final Location location) {
        if (!this.board.exists(location)) {
            return;
        }
        if (!this.tabs.contains(location)) {
            this.tabs.add(location);
        }
        this.board.open(location);
    }

    /// Closes a tab; the main circuit's tab stays.
    ///
    /// @param location the location of the tab
    public void close(final Location location) {
        final var index = this.tabs.indexOf(location);
        if (index <= 0) {
            return;
        }
        this.tabs.remove(index);
        if (location.equals(this.board.location())) {
            this.board.open(this.tabs.get(index - 1));
        }
    }

    /// Returns the title of a tab.
    ///
    /// @param location the location of the tab
    /// @return the designator of the instance and the name of the circuit
    public String title(final Location location) {
        final var name = this.board.circuit(location.circuitId()).map(Circuit::name)
                .orElse(location.circuitId());
        return location.path().filter(p -> !p.isEmpty())
                .map(p -> Messages.format("hierarchy.instance", p.getLast().toUpperCase(Locale.ROOT), name))
                .orElse(name);
    }

    private void update() {
        final var project = this.board.project();
        final var location = this.board.location();
        // compared by identity: every change makes a new project
        if (project == this.shownProject && location.equals(this.shownLocation)) {
            return;
        }
        final var projectChanged = project != this.shownProject;
        this.shownProject = project;
        this.shownLocation = location;
        if (projectChanged) {
            final var main = Location.main(project.main());
            updateTabs(main, location);
            this.tree.set(node(project, main, project.main(), 0));
            updateProjectCircuits(project);
        } else if (!this.tabs.contains(location)) {
            this.tabs.add(location);
        }
        this.current.set(location);
        this.breadcrumbs.setAll(crumbs(project, location));
    }

    /// Drops the tabs of circuits that no longer exist.
    private void updateTabs(final Location main, final Location shown) {
        final var kept = new ArrayList<Location>();
        kept.add(main);
        this.tabs.stream().filter(tab -> !tab.equals(main) && this.board.exists(tab)).forEach(kept::add);
        if (!kept.contains(shown)) {
            kept.add(shown);
        }
        if (!kept.equals(this.tabs)) {
            this.tabs.setAll(kept);
        }
    }

    private void updateProjectCircuits(final Project project) {
        final var circuits = project.circuits().stream()
                .filter(circuit -> !circuit.id().equals(project.main()))
                .map(circuit -> new ProjectCircuit(circuit.id(), circuit.name())).toList();
        if (!circuits.equals(this.projectCircuits)) {
            this.projectCircuits.setAll(circuits);
        }
    }

    private Node node(final Project project, final Location location, final String label, final int depth) {
        final var children = new ArrayList<Node>();
        final var editor = this.board.editorOn(location.circuitId());
        if (depth < MAX_DEPTH) {
            for (final var component : editor.circuit().components()) {
                editor.definition(component).ifPresent(definition -> children.add(node(project,
                        location.child(component.id(), definition.id()), Messages.format("hierarchy.instance",
                                component.id().toUpperCase(Locale.ROOT), definition.name()), depth + 1)));
            }
        }
        final var name = depth == 0 ? project.circuit(label).map(Circuit::name).orElse(label) : label;
        return new Node(name, location, children);
    }

    private List<Crumb> crumbs(final Project project, final Location location) {
        if (location.path().isEmpty()) {
            return List.of(new Crumb(title(location), location));
        }
        final var crumbs = new ArrayList<Crumb>();
        var step = Location.main(project.main());
        crumbs.add(new Crumb(title(step), step));
        for (final var id : location.path().get()) {
            final var editor = this.board.editorOn(step.circuitId());
            final var definition = editor.circuit().component(id).flatMap(editor::definition);
            if (definition.isEmpty()) {
                break;
            }
            step = step.child(id, definition.get().id());
            crumbs.add(new Crumb(title(step), step));
        }
        return crumbs;
    }
}
