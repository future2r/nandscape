# nandscape

Editor and simulator for digital logic circuits, made for teaching, with Java 27 and JavaFX 27. The specification is
`docs/plan.md` with the mockups in `docs/design/`. Implement one milestone per session; when the plan does not answer a
question, ask instead of guessing and add the answer to the plan.

## Build

- Maven Wrapper on JDK 27 (`JAVA_HOME`); compiling, tests, `exec:exec`, jlink and jpackage use the JDK 27 toolchain from
  `~/.m2/toolchains.xml`.
- `mvnw verify`: compiles with `-Xlint:all -Werror`, runs Checkstyle (also on tests), all tests, and javadoc with
  doclint (every public and protected element needs a complete doc comment).
- `mvnw compile exec:exec` starts the application; `mvnw -Ppackage package` builds `target/image`, `target/dist` and a
  ZIP.
- Project-specific values go into the POM's "Project" properties; all versions are pinned as properties (updates:
  `mvnw versions:display-plugin-updates versions:display-property-updates`).

## Rules

- Never start the application without asking first: it opens a window on the user's PC.
- Run `mvnw verify` before every commit and commit only if it passes; then check the diff for leftovers (debug output,
  commented-out code, missing tests).
- Everything is in English: code, identifiers, Javadoc, documentation.
- Doc comments are Markdown only (`///`, JEP 467), never `/** */`.
- `var` wherever the type stays exactly the same (not with `null`, lambdas, array initializers, widening or boxing).
- `final` on every local variable, parameter and catch parameter that is not reassigned; instance fields always with
  `this.` (Checkstyle enforces both).
- `Main` in the root package only launches `NandscapeApp`, the JavaFX application class.
- Settings use `java.util.prefs` under `name/ulbricht/nandscape`; tests use the in-memory preferences factory.
- Text files follow `.editorconfig`.

## Project specifics

- Only `view` and the root package may use JavaFX. The package layout is in `docs/plan.md` under "Architecture".
- MVVM: `MainViewModel` holds all state and commands and needs no running JavaFX; `MainViewController` only binds and
  forwards. The UI is built in FXML where possible, in Java only what is drawn or computed.
- Colors are defined only in `MainView.css` (dark in the media query); the circuit board keeps its colors in both.
- Every text exists in `messages.properties` (English) and `messages_de.properties` (German); `MessagesTest` checks
  the keys.
- Tests need no display: JavaFX runs headless (`test.jvm.options`).
- UI without a window: `mvnw test -Dtest=MainViewTest` with `-Dscreenshot=target/screenshot.png` (light, English),
  `-Dscreenshot.dark=…` (dark, German), `-Dscreenshot.library=target/library` (every library circuit) or
  `-Dscreenshot.examples=target/examples` (every example). After a visible change, render `docs/screenshot.png`
  again.
- Generated files are never edited by hand; change the generator, run it and commit its output:
  - icons (PNG/ICO/ICNS): `java tools/IconGenerator.java`
  - library circuits and examples (`library/`, `examples/` in the resources): after `mvnw compile`,
    `java -cp target/classes tools/LibraryGenerator.java`
