# The Zone • Quick start

**Install** the supplied `TheZone.jar` in MotiveWave using **Study → All Studies → Import → Add**. Select the JAR and click **Import**. Choose **Study → qseworks → The Zone**, review the settings and click **Add**. The [earlier v1.0.0 release](https://github.com/qseworks/motivewave-the-zone/releases/download/v1.0.0/TheZone.jar) predates the menu change.

**Read the chart.** Each zone projects the entire high–low range of one bar. Orange H marks an upper range. Teal L marks a lower range. Hover over a boundary for the prices and times. A revisit can overlap only part of the range. The overlay creates no alerts, entry signals or orders.

**Choose bars by hand.** Find the strip at the bottom of the price panel. Align the pointer with the center of a closed candle and click in the strip for an upper pin. Shift-click for a lower pin. Repeat to remove it. Use **Place strip near top** if volume intercepts clicks. Dotted lines identify the source. Dashed shading starts at the latest completed close at selection. Rewinding before then hides the pin.

**Change modes.** Double-click a boundary to edit the study. Automatic detection and manual pins work together by default. Turn off **Detect highs and lows** to use manual pins alone. Hide **Show pinned zones** and **Show pin strip** to see only automatic zones. Automatic changes leave pins intact.

**Tune detection.** The defaults compare 126 completed bars including the candidate and wait three more closes. At least 129 closed bars and a qualifying extreme are required. Earliest ties win. A close strictly beyond the extreme ends a zone. A newer confirmed zone replaces the same side. Expiry is off. These are configurable choices.

**Try the included example.** With a three-bar lookback and zero confirmation, synthetic bar 3 gives 343–354 and bar 5 gives 320–342. Bar 7 overlaps both. The project README shows both modes with illustrations and settings screenshots.
