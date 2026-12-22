# The Zone for MotiveWave

Project the full range of a swing high or low across a price chart. Let the study find extremes, pin bars by hand, or use both together. **The Zone** draws an overlay only. It creates no trade signals, alerts or orders.

![A synthetic seven-bar chart showing a 343–354 upper zone in orange and a 320–342 lower zone in teal](docs/images/automatic.png)

*The third bar sets the upper range. The fifth sets the current lower range. The seventh enters both without reaching either extreme. The study drew the overlay on synthetic one-minute bars with a three-bar lookback and zero confirmation bars.*

[Quick start](TheZone-Guide.md) · [Install](#install) · [Pin a bar](#pin-a-bar) · [Automatic settings](#automatic-settings) · [Build and test](#build-and-test) · [Verification](docs/verification.md)

## Install

The current build targets **MotiveWave 7.1.7 on macOS** and Java 25 bytecode. The linked v1.0.0 release predates the menu change.

1. Use the supplied `dist/TheZone.jar` for the **qseworks** menu. You can also [download the earlier TheZone.jar](https://github.com/qseworks/motivewave-the-zone/releases/download/v1.0.0/TheZone.jar) from [release v1.0.0](https://github.com/qseworks/motivewave-the-zone/releases/tag/v1.0.0) or [build it from source](#build-and-test).
2. In a chart, open **Study → All Studies → Import → Add**. Select the JAR and click **Import**.
3. Select **Study → qseworks → The Zone** or filter for **The Zone** in All Studies, select the overlay and click **OK**. Review the **Zones** tab and click **Add**.

| Find the overlay | Choose the settings |
| --- | --- |
| [![The Zone selected in All Studies with Overlay checked and Signal blank](docs/images/all-studies.jpg)](docs/images/all-studies.jpg) | [![The Zone settings showing a 126-bar lookback, three later bars and both modes enabled](docs/images/settings.jpg)](docs/images/settings.jpg) |

*Screenshots from MotiveWave. Select either image to see the full dialog. Double-click a zone boundary on the chart to edit the study.*

## Pin a bar

Find the narrow **The Zone** strip along the bottom of the price panel. Line up the pointer with the center of a completed candle, then click **in the strip**. If volume intercepts clicks, enable **Place strip near top**.

| Gesture | Result |
| --- | --- |
| Click | Pin an upper zone from that bar’s full range |
| Shift-click | Pin a lower zone from that bar’s full range |
| Repeat the same gesture | Remove that visible pin |
| Use the opposite gesture on a pinned bar | Change its side, leaving the other pins in place |

![Manual upper and lower zones on the same seven bars, with dotted references followed by dashed, shaded projections](docs/images/manual.png)

*Both pins were placed at 09:36 UTC. Dotted lines trace the selected bars. Dashed edges and shading start at the latest completed close when the bars were selected. Rewinding before that close hides those pins, including their dotted guides.*

- **Manual only** — turn off **Detect highs and lows**. Automatic changes, breaks and expiry leave pins intact.
- **Automatic only** — turn off **Show pinned zones** and **Show pin strip**. Hiding pins keeps them in the study.
- **Both** — leave all three controls on. Hover over an edge to see the range, anchor time and confirmation or selection time.

## Automatic settings

An upper anchor must hold the highest high in its window. A lower anchor must hold the lowest low. The two sides are independent. An outside bar can qualify for both.

| Setting | Default | How it works |
| --- | --- | --- |
| Lookback | 126 bars | Includes the candidate itself. This roughly spans six months on many five-session daily charts. On a weekly chart it means 126 weeks. |
| Confirmation | 3 later bars | The extreme must survive these completed bars. Shading begins at the confirming close. Zero starts at the anchor close. |
| Equal extremes | First wins | Resolve ties across the entire lookback and confirmation window. Choose the first occurrence, the last, or reject tied candidates. |
| End zone on | Close beyond extreme | A close strictly above an upper high or below a lower low ends the zone. Other choices use the wick at bar close or ignore breaks. |
| Expiry | 0, off | A positive value ends a zone after that many completed bars following confirmation. |
| Appearance | 10% fill | Orange marks upper ranges and teal marks lower ranges. Colors, fill and range labels are adjustable. |

**No automatic zones yet?** The defaults require at least 129 completed bars and a qualifying extreme. Each new same-side confirmation ends the previous projection at that close. Earlier segments stay visible. Touching a boundary alone does not break a zone.

## Source and interpretation

Jeffrey Kennedy’s “Trading in the Zone” in *The Best of Trader’s Classroom*, printed pp. 41–42 (PDF pp. 44–45), uses both wicks of **one bar**. In the daily Wheat example the mid-July 2005 six-month high was 354 and the same bar’s low was 343. Price later revisited that range in September. The weekly, hourly and one-minute examples show how the same idea applies at different scales.

The study treats a revisit as an overlap with the existing range. A return to the original extreme is unnecessary. The numerical detection rules, confirmation delay, tie policy, replacement and expiry above are implementation choices. The illustrations and tests make no claim about trading performance.

## Build and test

Use a JDK that supports `--release 25` and the SDK supplied with your installation. On macOS the build looks for `/Applications/MotiveWave.app/Contents/Java/mwave_sdk.jar`.

```sh
./build.sh
./test-sdk.sh
```

The first command compiles the study, validates the JAR and runs the engine tests. The second runs the macOS SDK checks on synthetic data and regenerates both chart illustrations in `dist/`. Neither command installs an extension. See [compatibility, test results and limitations](docs/verification.md) for alternate paths and the desktop test procedure.

### Official references

- MotiveWave’s [SDK programming guide](https://www.motivewave.com/sdk/MotiveWave_SDK_Programming_Guide.md) and [package index](https://motivewave.com/llms.txt)
- Markdown API references for [studies](https://www.motivewave.com/sdk/api/study.md), [drawing](https://www.motivewave.com/sdk/api/draw.md), [common types](https://www.motivewave.com/sdk/api/common.md), [settings descriptors](https://www.motivewave.com/sdk/api/common.desc.md) and [menus](https://www.motivewave.com/sdk/api/common.menu.md)
- MotiveWave instructions for [adding a custom study](https://docs.motivewave.com/knowledge-base/study/add-a-custom-study) and [using replay](https://docs.motivewave.com/user-guide/replay-mode)
