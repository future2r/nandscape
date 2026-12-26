# nandscape

An editor and simulator for digital logic circuits, made for teaching, with Java 27 and JavaFX 27. Every building block
can be opened as a glass box to show what it is made of – from a 7-segment decoder down to single NAND gates. The
canvas looks like a circuit board, the components like chips on it.

![nandscape: the main window](docs/screenshot.png)

## Features

- **Components:** gates (NOT, AND, OR, NAND, NOR, XOR; 2–4 inputs, adjustable delay), switches, buttons, clocks,
  constants, power-on reset, LEDs, traffic lights, 7-segment displays, dot matrix displays (5×7 or 8×8, multiplexed,
  with afterglow), ROMs with up to 256 words of 8 bits, probes, pins and notes.
- **Simulation:** values 0, 1 and X, gate delays, random power-up values from a settable seed, detection of oscillation;
  real time, slow motion down to one tick per second, or step by step from clock edge to clock edge.
- **Logic analyzer:** a row per probe anywhere in the hierarchy, groups of probes shown as a number, zoom from
  seconds down to single ticks, a cursor with the values at that time, and a trigger that marks a chosen change.
- **Hierarchy:** a selection becomes a sub-circuit; a double-click opens its chip as a glass box while the simulation
  runs. Hierarchy tree, tabs and path bar show where you are.
- **Library and examples:** adders, multiplexer, decoders, latches, flip-flops, counters, register, a 7-segment and a
  traffic light decoder, all built from gates; examples such as a counter with a display, a pedestrian traffic light,
  three versions of its controller that show where glitches come from and how an output register stops them, and a
  digit that a ROM draws row by row on a dot matrix. Library circuits become editable after "Copy into project".
- English and German, light and dark appearance.

## Requirements

JDK 27 as `JAVA_HOME` (Maven runs on it) and as a toolchain in `~/.m2/toolchains.xml` (compiling, tests, running and
packaging use it).

## Build and run

| Command (`mvnw.cmd` on Windows) | Result |
|---|---|
| `./mvnw verify` | Compiles (warnings are errors), Checkstyle, tests, Javadoc check |
| `./mvnw compile exec:exec` | Starts the application |
| `./mvnw -Ppackage package` | Runtime image (`target/image`), application folder (`target/dist/nandscape`) and its ZIP |

## Releases

A release is a commit with the version without `-SNAPSHOT` and a tag `vX.Y.Z`. To release `1.0.0` from an up-to-date
`main` without local changes (`app.version` in `pom.xml` already `1.0.0`; the quotes are for PowerShell):

```
./mvnw versions:set "-DnewVersion=1.0.0" "-DgenerateBackupPoms=false"
./mvnw verify
git commit -am "Release 1.0.0"
git tag v1.0.0
./mvnw versions:set "-DnewVersion=1.0.1-SNAPSHOT" "-DgenerateBackupPoms=false"
./mvnw versions:set-property "-Dproperty=app.version" "-DnewVersion=1.0.1" "-DgenerateBackupPoms=false"
./mvnw verify
git commit -am "Start development of 1.0.1"
git push origin main v1.0.0
```

The tag starts `release.yml`, which builds, tests and publishes a GitHub release with ZIPs for Windows and Linux (x64).
If it fails because of the code, fix it and release the next version instead of moving the tag.

## License

[MIT License](LICENSE)

The board lettering uses IBM Plex Sans Condensed, licensed under the
[SIL Open Font License 1.1](src/main/resources/name/ulbricht/nandscape/fonts/OFL.txt).
