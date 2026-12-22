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
- **Editing:** drag and drop, wires with corners and junctions, undo/redo, clipboard, properties panel (with a grid of
  dots and a word list in hex or binary for the content of a ROM), zoom and pan; projects are saved as `.nandscape`
  files (XML).
- English and German, light and dark appearance.

## Installation

Unpack the ZIP for your system from the releases and start `nandscape.exe` (Windows) or `bin/nandscape` (Linux). It
brings its own Java runtime. The application is not signed, so Windows SmartScreen may ask once before running it.

## Usage

Drag components from the palette onto the board and drag from pin to pin to draw a wire (clicks on the way set corners;
ending on a wire branches off it). F5 starts the simulation; click switches and buttons to operate them.

| Key or mouse | Action |
|---|---|
| F5, F6 | Run or pause, step to the next clock edge |
| Ctrl+N, Ctrl+O, Ctrl+S, Ctrl+Shift+S | New, open, save, save as |
| Ctrl+Z, Ctrl+Y, Ctrl+X, Ctrl+C, Ctrl+V, Delete, Ctrl+A | Undo, redo, cut, copy, paste, delete, select all |
| Ctrl+Shift+N, Ctrl+0, Esc | New circuit, fit to window, cancel the wire |
| Double-click, Ctrl+double-click or Ctrl+Enter on a chip | Open it as a glass box, in a tab of its own |
| Ctrl+wheel, wheel, Shift+wheel | Zoom, scroll vertically, horizontally |
| Middle button or Space+drag | Pan |
| Ctrl+L | Show or hide the logic analyzer |
| Analyzer: wheel, drag or Shift+wheel, click, Esc | Zoom, move in time, set the cursor, remove it |

On macOS the menu shortcuts use Cmd instead of Ctrl.

## Requirements

- JDK 27, with `JAVA_HOME` pointing to it, and an entry for it in `~/.m2/toolchains.xml` (Maven comes with the
  wrapper):

  ```xml
  <toolchains>
      <toolchain>
          <type>jdk</type>
          <provides>
              <version>27</version>
          </provides>
          <configuration>
              <jdkHome>/path/to/jdk-27</jdkHome>
          </configuration>
      </toolchain>
  </toolchains>
  ```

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
