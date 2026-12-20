/// The simulation core: logic values, nets, primitives, the event queue and the scheduler. Independent of JavaFX.
///
/// A [Netlist] describes a flat circuit: nets and the primitives between them. A [Simulation] runs it with gate
/// delays: one tick is one nanosecond, and every change of a primitive output reaches its net `delay` ticks after
/// the input change that caused it (transport delay, so even pulses shorter than the delay propagate).
package name.ulbricht.nandscape.sim;
