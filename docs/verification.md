# Verification and compatibility

[Back to The Zone](../README.md)

## Desktop and SDK

The desktop reported **MotiveWave 7.1.7** at startup. The macOS bundle’s short version was only 7.0. The installed SDK and application classes both use class-file version 69, so the build targets Java 25. The bundled runtime reported 27.0.1.1. The test build used javac 26.0.2.1 with `--release 25`, `-Xlint:all` and `-Werror`. Other desktop versions and operating systems were not tested.

The official [Markdown references](../README.md#official-references) guided the study lifecycle, chart drawing, settings and mouse interactions. Signatures were checked against the installed SDK with `javap`. For example, the Markdown describes `getFigures()` as returning `List<Figure>` while the installed binary exposes a raw list. The code checks each figure’s type. The SDK and other vendor libraries remain outside the repository and the study JAR.

| Verified file | SHA-256 |
| --- | --- |
| Installed SDK | `e38e24e53890ffa0bc4eefb4c956f1c4a7a112bb6354de58bbc17a5751bdea30` |
| Current study JAR (headless tests) | `eb55ff6e34e7faa1ed9202f744f460bb817d8c0b28ae7560da72a78f3fe9a0e3` |
| Earlier study JAR (desktop tests) | `2ec257698a386beda18c9901aef5c08f97546b43085d1c90c0dccb8225426eac` |

The study JAR contains only the manifest and compiled classes under `thezone/`. Two builds with the same toolchain produced identical JARs. The SDK harness verified the `qseworks` menu name. Desktop and desktop replay checks below predate the menu change. A different JDK may produce a different checksum.

## What ran

| Check | Result |
| --- | --- |
| [Engine](../test/thezone/ZoneEngineTest.java) | 56,197 assertions passed, covering both sides, insufficient history, confirmation, ties, invalid data, invalidation, expiry and replacement. |
| Chronological consistency | For 54 rule combinations, a separate full-window scan and the streaming calculation agreed after every one of 260 closes on each side. The history built with all later bars present agreed at each earlier close. |
| [SDK harness](../test/thezone/StudyTest.java) | 86 assertions passed, including registration from the JAR, bar callbacks, rendered pixels, chart clicks, menu actions, hidden settings, rewinding, symbol and timeframe changes, and both strip placements. |
| Desktop | Imported through **All Studies**, selected the overlay, added it on an untitled chart, and tested a 12-bar lookback with three confirmation bars. Both automatic sides, both manual gestures, selective removal, moving the strip and preserving pins with detection disabled were observed. |
| Replay | In a window-only desktop replay, rewinding hid the later pin and advancing restored it at its recorded close. The final build repeated the desktop add-and-pin check. The last replay edge cases were exercised in the SDK harness. |

Desktop checks used separate unsaved charts. Both documentation screenshots show the study dialogs only. The chart images come from the packaged drawing code on synthetic axes and candles. The SDK harness uses the public no-argument constructor for registration. For data callbacks it uses SDK `SettingsBase` and simulated interfaces for the chart, instrument and data series. The full desktop settings object requires a running UI theme. A JavaFX native-access warning and a deprecated time-zone abbreviation appeared during the headless run.

**Limits.** Saving and reopening a real workspace across a restart was not tested. The SDK settings round-trip passed. The secondary right-click menu was tested through its SDK actions only. Click and Shift-click on the strip are the verified desktop workflow.

## Reproduce the seven-bar example

The [CSV fixture](../test/fixtures/TZ_SYNTHETIC.csv) contains invented one-minute bars in UTC. Only the 343–354 range is borrowed from the published Wheat example. It is independent of any broker or historical feed.

| Close | Lookback 3 and confirmation 0 |
| --- | --- |
| Bars 1 and 2 | Neither side has enough history. |
| Bar 3 | The upper projection begins at 343–354. |
| Bar 4 | A lower projection begins at 335–350. |
| Bar 5 | The new lower range of 320–342 replaces the previous lower projection. |
| Bar 7 | Its 337–344 range overlaps both active zones. |

Change confirmation to two bars and those same upper and lower anchors first become visible at the closes of bars 5 and 7 respectively. In the manual illustration, the upper and lower anchors are selected at the close of bar 6. Their filled portions start together.

## Rebuild locally

Run both scripts from the repository root. Set `JAVA_HOME` to your JDK if needed. With a nonstandard macOS installation, use matching paths for both commands.

```sh
export MW_CONTENTS="/path/to/MotiveWave.app/Contents"
export MW_SDK="$MW_CONTENTS/Java/mwave_sdk.jar"
./build.sh
./test-sdk.sh
```

The SDK harness runs with a temporary home and network access disabled using macOS `sandbox-exec`. It needs the desktop libraries for their runtime dependencies. The study itself imports only the public SDK and Java standard library.

To check the calculation engine with a JDK alone, run the following from the repository root.

```sh
mkdir -p build/engine
javac --release 25 -encoding UTF-8 -d build/engine \
  src/thezone/ZoneEngine.java test/thezone/ZoneEngineTest.java
java -ea -cp build/engine thezone.ZoneEngineTest
```

## Chart behavior

Use chronological time bars with positive duration. Incomplete bars are ignored. A malformed completed price bar ends automatic projections at its close and restarts the warm-up. The study rebuilds the history in a single pass on series, settings and bar changes. Correcting source data or loading older data can change a calculation because the input history has changed.

Pins belong to the study instance. Each stores the symbol, bar-size key, side, anchor start time and selection close. Price boundaries are read from the selected bar on recalculation. A missing or ambiguous timestamp is skipped. Switching symbols or bar sizes hides unmatched pins. Instruments sharing exactly the same symbol and bar-size key share the same scope. Removing or resetting the entire study can discard its pins. Range labels shorten or disappear when space is limited. Hover over a boundary for details.

For a desktop check, use an isolated unsaved time chart. Add the study, set the lookback and confirmation, and choose one upper and one lower pin. Turn automatic detection off and on. With replay linked to that window only, move behind the selection close and then advance past it. Close the test chart without saving.
