package name.ulbricht.nandscape.view;

import name.ulbricht.nandscape.model.Component;
import name.ulbricht.nandscape.model.Endpoint;
import name.ulbricht.nandscape.model.Wire;
import name.ulbricht.nandscape.sim.Logic;

/// What the parts of a drawn circuit show at the moment: the values of the simulation and the selection. The circuit
/// is the displayed one or the inside of one of its instances.
final class Signals {

    /// How often an oscillating net blinks, in nanoseconds per half period.
    private static final long BLINK = 250_000_000L;

    private final BoardViewModel viewModel;
    private final long now;
    /// The path of the instance the circuit is inside of, followed by `/`; empty for the displayed circuit.
    private final String prefix;

    private Signals(final BoardViewModel viewModel, final long now, final String prefix) {
        this.viewModel = viewModel;
        this.now = now;
        this.prefix = prefix;
    }

    /// Returns what the displayed circuit shows.
    ///
    /// @param now the time in nanoseconds, by which oscillating nets blink
    static Signals of(final BoardViewModel viewModel, final long now) {
        return new Signals(viewModel, now, "");
    }

    /// Returns what the inside of an instance shows.
    Signals inside(final Component instance) {
        return new Signals(this.viewModel, this.now, this.prefix + instance.id() + "/");
    }

    Logic value(final Endpoint endpoint) {
        return this.viewModel.value(this.prefix, endpoint);
    }

    /// Tells whether a pin of a component is 1.
    boolean isHigh(final Component component, final String pin) {
        return value(new Endpoint.PinEnd(component.id(), pin)) == Logic.ONE;
    }

    boolean isOscillating(final Endpoint endpoint) {
        return this.viewModel.isOscillating(this.prefix, endpoint);
    }

    /// Tells whether the oscillating nets are in the dim half of their blinking.
    boolean isBlinkDim() {
        return this.now / BLINK % 2 == 0;
    }

    boolean isOpenInput(final Component component, final String pin) {
        return this.viewModel.isOpenInput(this.prefix, component.id(), pin);
    }

    /// Tells whether a dot of a dot matrix is lit or still glows.
    boolean glows(final Component matrix, final int row, final int column) {
        return this.viewModel.glows(this.prefix, matrix.id(), row, column);
    }

    /// Tells whether a component or junction is selected; nothing is inside an instance.
    boolean isSelected(final String id) {
        return this.prefix.isEmpty() && this.viewModel.isSelected(id);
    }

    /// Tells whether a wire is selected; none is inside an instance.
    boolean isSelected(final Wire wire) {
        return this.prefix.isEmpty() && this.viewModel.isSelected(wire);
    }
}
