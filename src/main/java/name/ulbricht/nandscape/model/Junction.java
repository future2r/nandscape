package name.ulbricht.nandscape.model;

/// A point where wires meet.
///
/// @param id the id, unique among the components and junctions of its circuit
/// @param x  the column, in grid units
/// @param y  the row, in grid units
public record Junction(String id, int x, int y) {
}
