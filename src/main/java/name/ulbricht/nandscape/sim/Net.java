package name.ulbricht.nandscape.sim;

/// A connection between one driver and any number of readers. A net belongs to the [Netlist] that created it; its
/// value lives in a [Simulation].
public final class Net {

    private final int index;
    private final String name;

    Net(final int index, final String name) {
        this.index = index;
        this.name = name;
    }

    /// Returns the position of the net in its netlist.
    ///
    /// @return the index, from 0
    public int index() {
        return this.index;
    }

    /// Returns the name of the net, for example its hierarchical path.
    ///
    /// @return the name
    public String name() {
        return this.name;
    }

    @Override
    public String toString() {
        return this.name;
    }
}
