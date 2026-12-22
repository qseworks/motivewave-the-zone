package thezone;

import java.awt.Color;
import java.awt.Point;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.motivewave.platform.sdk.common.DataContext;
import com.motivewave.platform.sdk.common.DataSeries;
import com.motivewave.platform.sdk.common.Defaults;
import com.motivewave.platform.sdk.common.DrawContext;
import com.motivewave.platform.sdk.common.NVP;
import com.motivewave.platform.sdk.common.SettingsBase;
import com.motivewave.platform.sdk.common.desc.BooleanDescriptor;
import com.motivewave.platform.sdk.common.desc.ColorDescriptor;
import com.motivewave.platform.sdk.common.desc.DiscreteDescriptor;
import com.motivewave.platform.sdk.common.desc.EnabledDependency;
import com.motivewave.platform.sdk.common.desc.IntegerDescriptor;
import com.motivewave.platform.sdk.common.desc.StringDescriptor;
import com.motivewave.platform.sdk.common.menu.Menu;
import com.motivewave.platform.sdk.common.menu.MenuDescriptor;
import com.motivewave.platform.sdk.common.menu.MenuItem;
import com.motivewave.platform.sdk.common.menu.MenuSeparator;
import com.motivewave.platform.sdk.draw.Figure;
import com.motivewave.platform.sdk.study.Study;
import com.motivewave.platform.sdk.study.StudyHeader;

import thezone.ZoneEngine.Bar;
import thezone.ZoneEngine.Break;
import thezone.ZoneEngine.Rules;
import thezone.ZoneEngine.Side;
import thezone.ZoneEngine.Tie;
import thezone.ZoneEngine.Zone;

@StudyHeader(
    namespace = "custom.thezone", id = "THE_ZONE", name = "The Zone",
    label = "The Zone", menu = "qseworks",
    desc = "Projects the high and low of a confirmed extreme bar. On the strip, click for an upper zone or Shift-click for a lower zone.",
    overlay = true, signals = false, strategy = false, supportsBarUpdates = false)
public class TheZone extends Study {
  static final String AUTO = "auto", WINDOW = "window", WAIT = "confirmation", TIES = "ties",
      BREAK = "break", LIFE = "lifetime", MANUAL = "manual", STRIP = "strip", NEAR_TOP = "nearTop", PINS = "pins1",
      UPPER = "upperColor", LOWER = "lowerColor", FILL = "fill", LABELS = "labels";
  static final int DEFAULT_WINDOW = 126, DEFAULT_WAIT = 3, DEFAULT_FILL = 10;
  static final Color HIGH_COLOR = new Color(213, 99, 47), LOW_COLOR = new Color(0, 145, 141);
  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

  @Override public void initialize(Defaults defaults) {
    var sd = createSD();
    var tab = sd.addTab("Zones");
    var auto = tab.addGroup("Automatic zones");
    auto.addRow(new BooleanDescriptor(AUTO, "Detect highs and lows", true));
    auto.addRow(new IntegerDescriptor(WINDOW, "Lookback (bars)", DEFAULT_WINDOW, 2, 10000, 1)
        .setDescription("Includes the anchor bar. A full window is required."));
    auto.addRow(new IntegerDescriptor(WAIT, "Confirmation (later bars)", DEFAULT_WAIT, 0, 5000, 1)
        .setDescription("The extreme must hold through these additional closes. Zero confirms at the anchor close."));
    auto.addRow(new DiscreteDescriptor(TIES, "Equal extremes", Tie.EARLIEST.name(), List.of(
        new NVP("First wins", "EARLIEST"), new NVP("Last wins", "LATEST"), new NVP("Reject ties", "UNIQUE"))));
    auto.addRow(new DiscreteDescriptor(BREAK, "End zone on", Break.CLOSE.name(), List.of(
        new NVP("Close beyond extreme", "CLOSE"), new NVP("Wick beyond extreme", "WICK"),
        new NVP("Ignore breaks", "NEVER"))));
    auto.addRow(new IntegerDescriptor(LIFE, "Expiry (bars, 0 = off)", 0, 0, 100000, 1)
        .setDescription("Count completed bars after confirmation. A new same-side zone always replaces the old one."));
    sd.addDependency(new EnabledDependency(AUTO, WINDOW, WAIT, TIES, BREAK, LIFE));

    var manual = tab.addGroup("Manual zones");
    manual.addRow(new BooleanDescriptor(MANUAL, "Show pinned zones", true)
        .setDescription("Hiding keeps the pins. Automatic settings never remove them."));
    manual.addRow(new BooleanDescriptor(STRIP, "Show pin strip", true)
        .setDescription("Click for upper, Shift-click for lower. Repeat to remove. Right-click for the menu."));
    manual.addRow(new BooleanDescriptor(NEAR_TOP, "Place strip near top", false)
        .setDescription("Move the picker above volume or other studies that overlap the bottom of the chart."));
    sd.addDependency(new EnabledDependency(STRIP, NEAR_TOP));
    var saved = new StringDescriptor(PINS, "Pinned bars", "");
    saved.setAllowUserDefaults(false);
    sd.addInvisibleSetting(saved);

    var style = tab.addGroup("Appearance");
    style.addRow(new ColorDescriptor(UPPER, "Upper", HIGH_COLOR),
        new ColorDescriptor(LOWER, "Lower", LOW_COLOR));
    style.addRow(new IntegerDescriptor(FILL, "Fill opacity (%)", DEFAULT_FILL, 0, 70, 1));
    style.addRow(new BooleanDescriptor(LABELS, "Show range labels", true));
    sd.addQuickSettings(AUTO, WINDOW, WAIT, MANUAL, STRIP);
    createRD().setLabelPrefix("The Zone");
    // A manual pin needs only its own bar. Each automatic tracker enforces its full warm-up.
    setMinBars(1);
  }

  // Read the live study settings on each callback, including after a template change.
  SettingsBase inputs() { return getSettings(); }

  private static String scope(DataSeries series) {
    var instrument = series.getInstrument();
    var size = series.getBarSize();
    return instrument == null || size == null ? "" : Pin.chartKey(instrument.getSymbol(), size.getKey());
  }

  private static Bar read(DataSeries s, int i) {
    return new Bar(s.getStartTime(i), s.getEndTime(i), s.getHigh(i), s.getLow(i), s.getClose(i));
  }

  static String stamp(long time, ZoneId tz) {
    return TIME.format(Instant.ofEpochMilli(time).atZone(tz));
  }

  private static ZoneId timeZone(DataContext ctx) {
    var tz = ctx.getTimeZone();
    return tz == null ? ZoneOffset.UTC : tz.toZoneId();
  }

  private static Rules rules(SettingsBase settings) {
    return new Rules(settings.getInteger(WINDOW, DEFAULT_WINDOW), settings.getInteger(WAIT, DEFAULT_WAIT),
        Tie.valueOf(settings.getString(TIES, Tie.EARLIEST.name())),
        Break.valueOf(settings.getString(BREAK, Break.CLOSE.name())), settings.getInteger(LIFE, 0));
  }

  private static int lastClosed(DataSeries s) {
    int i = s.size() - 1;
    while (i >= 0 && !s.isBarComplete(i)) i--;
    return i;
  }

  @Override protected void calculateValues(DataContext ctx) {
    var s = ctx.getDataSeries();
    if (s == null || s.size() == 0) {
      setFigures(List.of());
      return;
    }
    var cfg = inputs();
    int last = lastClosed(s);
    long horizon = last < 0 ? Long.MIN_VALUE : s.getEndTime(last);
    var engine = cfg.is(AUTO, true) ? new ZoneEngine(rules(cfg)) : null;
    var pins = new HashMap<Long, Pin>();
    if (cfg.is(MANUAL, true)) {
      String chart = scope(s);
      for (var p : Pin.decode(cfg.getString(PINS, ""))) {
        if (chart.equals(p.scope()) && p.pickedAt() <= horizon) pins.put(p.start(), p);
      }
    }
    var manual = new ArrayList<Zone>();
    if (engine != null || !pins.isEmpty()) {
      for (int i = 0; i <= last; i++) {
        if (!s.isBarComplete(i)) continue;
        var bar = read(s, i);
        if (engine != null) engine.accept(bar);
        if (pins.isEmpty()) continue;
        var pin = pins.get(bar.start());
        if (pin != null && bar.valid() && uniqueTime(s, i)) {
          manual.add(Zone.pin(pin.side(), bar, pin.pickedAt()));
        }
      }
    }

    var zones = new ArrayList<Zone>();
    if (engine != null) zones.addAll(engine.zones());
    zones.addAll(manual);
    var figures = new ArrayList<Figure>();
    if (!zones.isEmpty()) figures.add(new ZoneLayer(zones, cfg, timeZone(ctx)));
    if (cfg.is(STRIP, true)) figures.add(new PinStrip(cfg.is(NEAR_TOP, false)));
    setFigures(figures);
  }

  // The inherited new-series and history callbacks already call calculateValues.
  @Override public void onBarClose(DataContext ctx) { calculateValues(ctx); }
  @Override public void onBarOpen(DataContext ctx) { calculateValues(ctx); }
  @Override public void onSettingsUpdated(DataContext ctx) { calculateValues(ctx); }

  private static boolean uniqueTime(DataSeries s, int i) {
    long t = s.getStartTime(i);
    return (i == 0 || s.getStartTime(i - 1) != t)
        && (i + 1 >= s.size() || s.getStartTime(i + 1) != t);
  }

  private static int selectedBar(DataSeries s, Point point, DrawContext draw) {
    if (point == null || !draw.getBounds().contains(point)) return -1;
    long time = draw.translate2Time(point.x);
    int i = s.findIndex(time);
    if (i < 0 || i >= s.size()) return -1;
    // MotiveWave plots the candle at its start time. Choose the nearest center
    // even if a click in its left half maps to the preceding period.
    int closest = i;
    double distance = Math.abs(draw.translateTimeD(s.getStartTime(i)) - point.x);
    for (int k = Math.max(0, i - 1); k <= Math.min(i + 1, s.size() - 1); k++) {
      double d = Math.abs(draw.translateTimeD(s.getStartTime(k)) - point.x);
      if (d < distance) { closest = k; distance = d; }
    }
    long start = s.getStartTime(closest);
    if (!s.isBarComplete(closest) || !uniqueTime(s, closest)) return -1;
    if (distance > Math.max(1, draw.getBarWidthAt(start) * 0.5 + 0.5)) return -1;
    return closest;
  }

  private void update(Pin pin, boolean remove) {
    var cfg = inputs();
    cfg.setValue(PINS, Pin.update(cfg.getString(PINS, ""), pin, remove));
    if (!remove) cfg.setValue(MANUAL, true);
    // MotiveWave recalculates the study after the menu action.
  }

  @Override public boolean onClick(Point point, int flags) {
    if ((flags & (CTRL_DOWN | META_DOWN | ALT_DOWN)) != 0) return true;
    for (Object figure : getFigures()) {
      if (!(figure instanceof PinStrip strip)) continue;
      var draw = strip.contextAt(point);
      if (draw == null) return true;
      var ctx = draw.getDataContext();
      var s = ctx.getDataSeries();
      if (s == null) return true;
      int i = selectedBar(s, point, draw);
      String chart = scope(s);
      if (i < 0 || chart.isEmpty() || !read(s, i).valid()) return true;
      var side = (flags & SHIFT_DOWN) == 0 ? Side.UPPER : Side.LOWER;
      var pin = new Pin(chart, side, s.getStartTime(i), s.getEndTime(lastClosed(s)));
      boolean remove = inputs().is(MANUAL, true) && Pin.decode(inputs().getString(PINS, "")).stream()
          .anyMatch(p -> p.scope().equals(chart) && p.start() == pin.start() && p.side() == side
              && p.pickedAt() <= pin.pickedAt());
      update(pin, remove);
      calculateValues(ctx);
      return false;
    }
    return true;
  }

  @Override public MenuDescriptor onMenu(String plotName, Point loc, DrawContext draw) {
    var ctx = draw.getDataContext();
    var s = ctx.getDataSeries();
    var items = new ArrayList<MenuItem>();
    if (s == null || s.size() == 0) return new MenuDescriptor(items, true);

    String chart = scope(s);
    var tz = timeZone(ctx);
    int last = lastClosed(s);
    long asOf = last < 0 ? Long.MIN_VALUE : s.getEndTime(last);
    int i = selectedBar(s, loc, draw);
    var bar = i < 0 ? null : read(s, i);
    if (!chart.isEmpty() && bar != null && bar.valid()) {
      String title = stamp(bar.start(), tz) + "   " + draw.format(bar.low()) + " – " + draw.format(bar.high());
      for (Side side : Side.values()) {
        var pin = new Pin(chart, side, bar.start(), asOf);
        String text = side == Side.UPPER ? "Pin upper  ·  " : "Pin lower  ·  ";
        items.add(new MenuItem(text + title, () -> update(pin, false)));
      }
    } else {
      var hint = new MenuItem("Choose a completed bar with a unique start time");
      hint.setDisabled(true);
      items.add(hint);
    }
    var remove = new ArrayList<MenuItem>();
    for (var pin : Pin.decode(inputs().getString(PINS, ""))) {
      if (!chart.equals(pin.scope()) || pin.pickedAt() > asOf) continue;
      var text = (pin.side() == Side.UPPER ? "Upper  ·  " : "Lower  ·  ") + stamp(pin.start(), tz);
      remove.add(new MenuItem(text, () -> update(pin, true)));
    }
    if (!remove.isEmpty()) items.add(new Menu("Remove manual zone", remove));
    items.add(new MenuSeparator());
    return new MenuDescriptor(items, true);
  }
}
