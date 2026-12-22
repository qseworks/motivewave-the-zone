package thezone;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.function.BiFunction;
import javax.imageio.ImageIO;

import com.motivewave.platform.sdk.common.BarSize;
import com.motivewave.platform.sdk.common.DataContext;
import com.motivewave.platform.sdk.common.DataSeries;
import com.motivewave.platform.sdk.common.Defaults;
import com.motivewave.platform.sdk.common.DrawContext;
import com.motivewave.platform.sdk.common.Instrument;
import com.motivewave.platform.sdk.common.SettingsBase;
import com.motivewave.platform.sdk.common.menu.Menu;
import com.motivewave.platform.sdk.common.menu.MenuItem;
import com.motivewave.platform.sdk.draw.Figure;
import com.motivewave.platform.sdk.study.Study;
import com.motivewave.platform.sdk.study.StudyHeader;

import thezone.ZoneEngine.Bar;
import thezone.ZoneEngine.Side;
import thezone.ZoneEngine.Zone;

/** Exercises the packaged study using real SDK classes and entirely synthetic chart inputs. */
final class StudyTest {
  private static int checks;
  private static void check(boolean ok, String description) {
    checks++;
    if (!ok) throw new AssertionError(description);
  }

  // Full Settings depends on a running desktop theme. Only substitute its SDK base store.
  private static final class Fixture extends TheZone {
    private final SettingsBase values;
    Fixture(Defaults defaults) {
      initialize(defaults);
      values = new SettingsBase(getSettingsDescriptor());
    }
    @Override SettingsBase inputs() { return values; }
    ZoneLayer layer() {
      for (Object f : getFigures()) if (f instanceof ZoneLayer z) return z;
      return null;
    }
    List<Zone> zones() { return layer() == null ? List.of() : layer().zones(); }
    List<Zone> pins() { return zones().stream().filter(Zone::manual).toList(); }
  }

  private static <T> T proxy(Class<T> type, BiFunction<String, Object[], Object> fn) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
        (obj, method, args) -> switch (method.getName()) {
          case "toString" -> "Synthetic " + type.getSimpleName();
          case "hashCode" -> System.identityHashCode(obj);
          case "equals" -> obj == args[0];
          default -> fn.apply(method.getName(), args);
        }));
  }

  private static final int WIDTH = 1040, HEIGHT = 502, STEP = 108;
  private static final Rectangle PLOT = new Rectangle(48, 90, 934, 352);
  private static final Color BG = new Color(250, 251, 253), FG = new Color(31, 46, 63);
  private final List<Bar> data;
  private int length, complete, offset;
  private boolean dark;
  private String symbol = "TZ_SYNTHETIC";
  private BarSize size = BarSize.minute(1);
  private final Defaults defaults;
  private final DataSeries series;
  private final DataContext context;
  private final DrawContext canvas;
  private final Fixture study;

  private static int y(double value) { return (int) (PLOT.y + (359 - value) * 7.5); }
  private static int x(int i) { return PLOT.x + STEP * i; }
  private long start() { return data.get(offset).start(); }
  private long end() { return data.get(offset + length - 1).end(); }
  private long time(double px) { return start() + Math.round((px - PLOT.x) / STEP * 60000); }

  private Object seriesValue(String name, Object[] args) {
    int i = args != null && args[0] instanceof Integer n ? n : -1;
    return switch (name) {
      case "hasData" -> length > 0;
      case "size" -> length;
      case "getBarSize" -> size;
      case "getStartTime" -> data.get(offset + i).start();
      case "getEndTime" -> data.get(offset + i).end();
      case "isBarComplete" -> i < complete;
      case "findIndex" -> (int) Math.floorDiv((Long) args[0] - start(), 60000L);
      case "getVisibleStartTime" -> start();
      case "getVisibleEndTime" -> end();
      case "getHigh", "getLow", "getClose" -> {
        if (i < 0 || i >= complete) throw new AssertionError("read an unfinished bar");
        var bar = data.get(offset + i);
        yield (float) (name.equals("getHigh") ? bar.high() : name.equals("getLow") ? bar.low() : bar.close());
      }
      default -> throw new AssertionError("Unexpected series call " + name);
    };
  }

  StudyTest() throws IOException {
    data = ZoneEngineTest.wheat();
    defaults = proxy(Defaults.class, (name, a) -> switch (name) {
      case "getFont" -> new Font(Font.SANS_SERIF, Font.PLAIN, 12);
      case "getBackgroundColor" -> dark ? FG : BG;
      case "getTextColor" -> dark ? BG : FG;
      default -> throw new AssertionError("Unexpected defaults call " + name);
    });
    var instrument = proxy(Instrument.class, (name, a) -> {
      if (name.equals("getSymbol")) return symbol;
      throw new AssertionError("Unexpected instrument call " + name);
    });
    series = proxy(DataSeries.class, (name, a) ->
        name.equals("getInstrument") ? instrument : seriesValue(name, a));
    context = proxy(DataContext.class, (name, a) -> switch (name) {
      case "getDataSeries" -> series;
      case "getTimeZone" -> TimeZone.getTimeZone("UTC");
      default -> throw new AssertionError("Unexpected data call " + name);
    });
    canvas = proxy(DrawContext.class, (name, a) -> switch (name) {
      case "getDataContext" -> context;
      case "getDefaults" -> defaults;
      case "getBounds" -> new Rectangle(PLOT);
      case "translateTimeD" -> PLOT.x + STEP * (((Long) a[0] - start()) / 60000.0);
      case "translate2Time" -> time((double) a[0]);
      case "getBarWidthAt" -> (double) STEP;
      case "translateValueD" -> (double) y((double) a[0]);
      case "format" -> String.format(Locale.ROOT, "%.0f", a[0]);
      default -> throw new AssertionError("Unexpected drawing call " + name);
    });
    study = new Fixture(defaults);
  }

  private void registration() throws ReflectiveOperationException {
    Class<? extends Study> type = Class.forName("thezone.TheZone").asSubclass(Study.class);
    check(type.getProtectionDomain().getCodeSource().getLocation().toString().endsWith("TheZone.jar"), "load JAR");
    Study direct = type.getConstructor().newInstance();
    direct.initialize(defaults);
    direct.onLoad(defaults);
    var h = type.getAnnotation(StudyHeader.class);
    check(h != null && h.name().equals("The Zone") && h.overlay() && h.menu().equals("qseworks"), "registration");
    check(!h.strategy() && !h.signals() && direct.getRuntimeDescriptor().getSignals().isEmpty(), "overlay only");
    var sd = direct.getSettingsDescriptor();
    check(sd.getSetting(TheZone.PINS) != null && !sd.getSetting(TheZone.PINS).isAllowUserDefaults(), "private pins");
    check(sd.getDefaultValue(TheZone.WINDOW).equals(126) && sd.getDefaultValue(TheZone.WAIT).equals(3),
        "descriptor defaults");
    check(direct.getMinBars() == 1 && direct.getFigures().isEmpty(), "manual warm-up");
    System.out.println("Registered public no-arg entry: " + h.menu() + " / " + h.name());
  }

  private MenuItem item(int i, String label) {
    var loc = new Point(x(i) + STEP / 2, (int) PLOT.getMaxY() - 7);
    var menu = study.onMenu("Price", loc, canvas);
    check(menu.isIncludeDefaultItems(), "standard menu retained");
    for (Object raw : menu.getMenuItems()) {
      var m = (MenuItem) raw;
      if (m.getText() != null && m.getText().startsWith(label)) return m;
    }
    throw new AssertionError("Missing menu item " + label);
  }

  private void select(int index, String name) {
    var action = item(index, name);
    check(!action.isDisabled() && action.getAction() != null, "available selection");
    action.getAction().run();
    study.onSettingsUpdated(context);
  }

  private BufferedImage render() {
    var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
    var g = image.createGraphics();
    try {
      for (Object raw : study.getFigures()) {
        Figure f = (Figure) raw;
        if (!f.isVisible(canvas)) continue;
        f.layout(canvas);
        f.draw(g, canvas);
      }
    } finally { g.dispose(); }
    return image;
  }

  private void replay() throws IOException {
    var cfg = study.inputs();
    study.onNewDataSeries(context);
    check(study.getFigures().isEmpty(), "empty chart");
    length = 7;
    complete = 7;
    study.onNewDataSeries(context);
    check(study.layer() == null && study.getFigures().size() == 1, "short series still has picker");
    var strip = (PinStrip) study.getFigures().getFirst();
    strip.layout(canvas);
    check(strip.contains(160, 437, canvas) && !strip.contains(160, 130, canvas), "narrow menu target");
    cfg.setValue(TheZone.WINDOW, 3);
    cfg.setValue(TheZone.WAIT, 0);
    for (int n = 1; n <= 7; n++) {
      length = n;
      complete = n - 1;
      study.onBarOpen(context);
      check(item(n - 1, "Choose a completed").isDisabled(), "no pin on in-progress bar");
      if (n == 3) check(study.zones().isEmpty(), "no early zone");
      complete = n;
      study.onBarClose(context);
      var z = study.zones();
      if (n == 3) check(z.size() == 1 && z.getFirst().anchor().equals(data.get(2)), "upper close");
      study.onDataSeriesUpdated(context);
      check(z.equals(study.zones()), "callback idempotence");
    }
    check(study.zones().size() == 3 && study.getFigures().size() == 2, "two active plus old lower");
    var chart = render();
    int middle = y(348);
    check(chart.getRGB(x(3) - 1, middle) == 0 && chart.getRGB(x(3) + 4, middle) != 0, "first known pixel");
    check(chart.getRGB(x(5) + 5, y(325)) != 0, "lower fill");
    check(study.layer().contains(x(4), y(354), canvas), "edge hit");
    check(!study.layer().contains(x(2), y(354), canvas), "no phantom hit");
    check(study.layer().getPopupMessage(x(4), y(354), canvas).contains("343 – 354"), "range tooltip");
    savePreview(chart);
    cfg.setValue(TheZone.WAIT, 2);
    study.onSettingsUpdated(context);
    chart = render();
    check(chart.getRGB(x(5) - 1, middle) == 0 && chart.getRGB(x(5) + 4, middle) != 0, "confirmation delay in drawing");
    System.out.println("Replayed seven bars via SDK lifecycle and rendered both zone sides");
  }

  private void manual() {
    var cfg = study.inputs();
    check(item(2, "Pin upper").getText().contains("09:32:00   343 – 354"), "menu time and bounds");
    check(item(7, "Choose a completed").isDisabled(), "empty chart margin");
    render();
    var below = new Point(x(2) - 4, 437);
    check(study.onClick(new Point(x(2), 200), 0), "click outside strip untouched");
    check(study.onClick(below, Study.CTRL_DOWN), "context click untouched");
    check(!study.onClick(below, 0), "click consumed");
    check(study.pins().size() == 1 && study.pins().getFirst().side() == Side.UPPER
        && study.pins().getFirst().anchor().equals(data.get(2)), "nearest center and upper pin");
    render();
    check(!study.onClick(below, Study.SHIFT_DOWN) && study.pins().getFirst().side() == Side.LOWER, "shift lower");
    render();
    check(!study.onClick(below, Study.SHIFT_DOWN) && study.pins().isEmpty(), "repeat unpins");
    select(1, "Pin upper");
    select(4, "Pin lower");
    check(study.pins().size() == 2 && study.zones().size() == 4, "both modes");
    var pin = study.pins().getFirst();
    check(pin.side() == Side.UPPER && pin.anchor().equals(data.get(1)) && pin.from() == end(), "manual anchor as-of");
    select(1, "Pin upper");
    check(study.pins().size() == 2, "idempotent pin");
    select(1, "Pin lower");
    check(study.pins().size() == 2 && study.pins().getFirst().side() == Side.LOWER, "reclassify one pin");
    cfg.setValue(TheZone.AUTO, false);
    study.clearState();
    study.onNewDataSeries(context);
    check(study.pins().equals(study.zones()) && study.pins().size() == 2, "manual only after clear");
    var image = render();
    check(image.getRGB(x(6), y(349)) == 0 && image.getRGB(x(7) + 4, y(349)) != 0, "no filled history before pin");
    check(study.layer().getPopupMessage(x(3), y(352), canvas).startsWith("Manual reference"), "retrospective guide");
    length = complete = 6;
    study.onDataSeriesUpdated(context);
    check(study.zones().isEmpty(), "rewind hides future pins");
    var earlyMenu = study.onMenu("Price", new Point(x(1), 437), canvas);
    for (Object m : earlyMenu.getMenuItems()) {
      check(!(m instanceof Menu), "rewound menu hides later pins");
    }
    var originalPins = cfg.getString(TheZone.PINS, "");
    render();
    check(!study.onClick(new Point(x(1), 437), Study.SHIFT_DOWN) && study.pins().size() == 1
        && study.pins().getFirst().from() == end(), "picking the same bar in earlier replay creates a visible pin");
    cfg.setValue(TheZone.PINS, originalPins);
    length = complete = 7;
    symbol = "OTHER";
    study.onNewDataSeries(context);
    check(study.zones().isEmpty(), "symbol scoping");
    symbol = "TZ_SYNTHETIC";
    size = BarSize.minute(5);
    study.onNewDataSeries(context);
    check(study.zones().isEmpty(), "bar-size scoping");
    size = BarSize.minute(1);
    offset = 1;
    length = complete = 6;
    study.onNewDataSeries(context);
    check(study.pins().size() == 2 && study.pins().getFirst().anchor().equals(data.get(1)), "history shifts");
    offset = 2;
    length = complete = 5;
    study.onDataSeriesUpdated(context);
    check(study.pins().size() == 1, "no substitution for missing anchor");
    offset = 0;
    length = complete = 7;
    cfg.setValue(TheZone.MANUAL, false);
    study.onSettingsUpdated(context);
    check(study.zones().isEmpty(), "hide pins");
    cfg.setValue(TheZone.AUTO, true);
    cfg.setValue(TheZone.WINDOW, 2);
    cfg.setValue(TheZone.LIFE, 1);
    cfg.setValue(TheZone.MANUAL, true);
    study.onSettingsUpdated(context);
    check(study.pins().size() == 2, "restore independent of automatic rules");
    var persisted = cfg.toJson();
    var fresh = new Fixture(defaults);
    fresh.inputs().fromJson(persisted);
    fresh.onNewDataSeries(context);
    check(fresh.pins().equals(study.pins()), "SDK settings persistence");
    var remove = (Menu) item(4, "Remove manual");
    check(remove.getItems().size() == 2, "remove by name");
    ((MenuItem) remove.getItems().getFirst()).getAction().run();
    study.onSettingsUpdated(context);
    check(study.pins().size() == 1 && study.pins().getFirst().anchor().equals(data.get(1)), "remove only chosen pin");
    cfg.setValue(TheZone.NEAR_TOP, true);
    study.onSettingsUpdated(context);
    render();
    var strip = (PinStrip) study.getFigures().getLast();
    check(strip.contains(170, 129, canvas) && !strip.contains(170, 437, canvas), "top strip position");
    check(!study.onClick(new Point(x(2), 129), 0) && study.pins().size() == 2, "top strip click");
    cfg.setValue(TheZone.STRIP, false);
    study.onSettingsUpdated(context);
    check(study.getFigures().size() == 1 && study.layer() != null, "hide strip");
    System.out.println("Manual menu: pin, reclassify, hide, reload, rewind, remove and chart scoping passed");
  }

  private void manualPreview() throws IOException {
    dark = true;
    length = complete = 6;
    study.inputs().setValue(TheZone.AUTO, false);
    study.onNewDataSeries(context);
    render();
    int stripY = (int) PLOT.getMaxY() - 7;
    check(!study.onClick(new Point(x(2), stripY), 0), "demo upper pin");
    render();
    check(!study.onClick(new Point(x(4), stripY), Study.SHIFT_DOWN), "demo lower pin");
    length = complete = 7;
    study.onBarClose(context);
    check(study.zones().size() == 2 && study.pins().stream().allMatch(z -> z.from() == data.get(5).end()),
        "demo pins available only after sixth close");
    var overlay = render();
    check(overlay.getRGB(x(6) - 5, y(348)) == 0 && overlay.getRGB(x(6) + 5, y(348)) != 0,
        "manual guide ends where pin fill begins");
    savePreview(overlay);
  }

  // The overlay is the actual packaged Figure output. Axes and candles are test fixtures.
  private void savePreview(BufferedImage overlay) throws IOException {
    var chart = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = chart.createGraphics();
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      var background = defaults.getBackgroundColor();
      var ink = defaults.getTextColor();
      var grid = dark ? new Color(52, 71, 93) : new Color(224, 230, 236);
      g.setColor(background); g.fillRect(0, 0, WIDTH, HEIGHT);
      g.setColor(ink); g.setFont(new Font("SansSerif", Font.BOLD, 24));
      g.drawString("The Zone", 48, 43);
      g.setFont(new Font("SansSerif", Font.PLAIN, 14));
      g.drawString(dark ? "Manual pins    /    Bars 3 and 5 selected at the close of bar 6    /    09:36 UTC"
          : "Synthetic replay    /    Seven one-minute bars    /    3-bar lookback    /    0 later bars", 48, 69);
      g.setFont(new Font("SansSerif", Font.PLAIN, 12));
      for (int p = 320; p <= 355; p += 5) {
        g.setColor(grid); g.drawLine(PLOT.x, y(p), x(8) + 70, y(p));
        g.setColor(ink); g.drawString(String.valueOf(p), 991, y(p) + 4);
      }
      g.drawImage(overlay, 0, 0, null);
      double open = 345;
      for (int i = 0; i < data.size(); i++) {
        var bar = data.get(i);
        int center = x(i) + STEP / 2;
        g.setColor(ink);
        g.drawLine(center, y(bar.high()), center, y(bar.low()));
        int top = Math.min(y(open), y(bar.close())), height = Math.abs(y(open) - y(bar.close()));
        g.setColor(open < bar.close() ? background : ink);
        g.fillRect(center - 12, top, 24, height);
        g.setColor(ink); g.drawRect(center - 12, top, 24, height);
        g.drawString("09:3" + i, center - 16, 462);
        open = bar.close();
      }
      g.setColor(dark ? new Color(198, 213, 231) : new Color(76, 94, 113));
      g.drawString(dark ? "Synthetic bars    /    Dots trace each anchor. Shading begins when the pins were placed."
          : "UTC    /    Illustrative prices only. The overlay is rendered by the study on synthetic axes.", 48, 489);
    } finally { g.dispose(); }
    ImageIO.write(chart, "png", Path.of(dark ? "dist/TheZone-pins.png" : "dist/TheZone-synthetic.png").toFile());
  }

  public static void main(String[] args) throws Exception {
    var test = new StudyTest();
    test.registration();
    test.replay();
    test.manual();
    new StudyTest().manualPreview();
    System.out.println("SDK checks passed: " + checks);
  }
}
