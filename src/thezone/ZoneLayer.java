package thezone;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import com.motivewave.platform.sdk.common.DrawContext;
import com.motivewave.platform.sdk.common.SettingsBase;
import com.motivewave.platform.sdk.draw.Figure;

import thezone.ZoneEngine.Side;
import thezone.ZoneEngine.Zone;

/** One immutable set of price/time ranges. Reproject on every chart layout. */
final class ZoneLayer extends Figure {
  private static final BasicStroke AUTO = new BasicStroke(1.35f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER);
  private static final BasicStroke MANUAL = dashed(1.8f, 7, 4);
  private static final BasicStroke REFERENCE = dashed(1.25f, 1.5f, 3);
  private final List<Zone> zones;
  private final Color upper, lower;
  private final int alpha;
  private final boolean labels;
  private final ZoneId tz;
  private volatile List<Band> layout = List.of();

  private record Band(Zone zone, double guide, double start, double end, double top, double bottom) {
    boolean hit(double x, double y) {
      return x >= guide && x <= end && (Math.abs(y - top) <= 3 || Math.abs(y - bottom) <= 3);
    }
  }

  ZoneLayer(List<Zone> zones, SettingsBase settings, ZoneId tz) {
    this.zones = List.copyOf(zones);
    this.tz = tz;
    upper = settings.getColor(TheZone.UPPER, TheZone.HIGH_COLOR);
    lower = settings.getColor(TheZone.LOWER, TheZone.LOW_COLOR);
    alpha = (int) Math.round(2.55 * settings.getInteger(TheZone.FILL, TheZone.DEFAULT_FILL));
    labels = settings.is(TheZone.LABELS, true);
    setUnderlay(true);
  }

  List<Zone> zones() { return zones; }
  @Override public boolean isVisible(DrawContext ctx) { return !zones.isEmpty(); }

  private static BasicStroke dashed(float width, float dash, float gap) {
    return new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{dash, gap}, 0);
  }

  private static Color alpha(Color c, int a) {
    return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
  }

  @Override public void layout(DrawContext ctx) {
    var bounds = ctx.getBounds();
    setBounds(bounds);
    var series = ctx.getDataContext().getDataSeries();
    long first = series.getVisibleStartTime(), last = series.getVisibleEndTime();
    var visible = new ArrayList<Band>();
    for (var z : zones) {
      // Only an explicitly pinned range gets an unfilled retrospective guide.
      long guideTime = z.manual() ? z.anchor().end() : z.from();
      if (z.until() <= first || guideTime > last) continue;
      double left = bounds.getMinX(), right = bounds.getMaxX();
      double guide = guideTime < first ? left : Math.max(left, ctx.translateTimeD(guideTime));
      double end = z.until() > last ? right : Math.min(right, ctx.translateTimeD(z.until()));
      if (!(end > guide)) continue;
      double start = z.from() == guideTime ? guide :
          (z.from() > last ? end : Math.clamp(ctx.translateTimeD(z.from()), guide, end));
      double y1 = ctx.translateValueD(z.anchor().high()), y2 = ctx.translateValueD(z.anchor().low());
      double top = Math.min(y1, y2), bottom = Math.max(y1, y2);
      if (bottom < bounds.getMinY() || top > bounds.getMaxY()) continue;
      visible.add(new Band(z, guide, start, end, top, bottom));
    }
    layout = List.copyOf(visible);
  }

  @Override public boolean contains(double x, double y, DrawContext ctx) {
    for (var b : layout) if (b.hit(x, y)) return true;
    return false;
  }

  private String range(Band b, DrawContext ctx) {
    var bar = b.zone.anchor();
    return ctx.format(bar.low()) + " – " + ctx.format(bar.high());
  }

  @Override public String getPopupMessage(double x, double y, DrawContext ctx) {
    var hits = new ArrayList<String>();
    for (var b : layout) {
      if (!b.hit(x, y)) continue;
      var z = b.zone;
      String source = z.manual() ? (x < b.start ? "Manual reference" : "Pinned") : "Automatic";
      String side = z.side() == Side.UPPER ? " upper" : " lower";
      hits.add(source + side + "   " + range(b, ctx)
          + "\nAnchor  " + TheZone.stamp(z.anchor().start(), tz)
          + (z.manual() ? "\nPinned as of  " : "\nConfirmed  ") + TheZone.stamp(z.from(), tz));
    }
    return hits.isEmpty() ? null : String.join("\n\n", hits);
  }

  private static void lines(Graphics2D g, Band b, double left, double right) {
    g.draw(new Line2D.Double(left, b.top, right, b.top));
    if (b.bottom != b.top) g.draw(new Line2D.Double(left, b.bottom, right, b.bottom));
  }

  @Override public void draw(Graphics2D graphics, DrawContext ctx) {
    Graphics2D g = (Graphics2D) graphics.create();
    try {
      g.clip(ctx.getBounds());
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      var bands = layout;
      for (var b : bands) {
        var color = b.zone.side() == Side.UPPER ? upper : lower;
        if (b.guide < b.start) {
          g.setColor(alpha(color, 150));
          g.setStroke(REFERENCE);
          lines(g, b, b.guide, b.start);
        }
        if (b.end <= b.start) continue;
        if (alpha > 0) {
          g.setColor(alpha(color, alpha));
          g.fill(new Rectangle2D.Double(b.start, b.top, b.end - b.start, b.bottom - b.top));
        }
        g.setColor(color);
        g.setStroke(b.zone.manual() ? MANUAL : AUTO);
        lines(g, b, b.start, b.end);
      }

      if (!labels) return;
      g.setFont(ctx.getDefaults().getFont().deriveFont(11f));
      var fm = g.getFontMetrics();
      var placed = new ArrayList<Rectangle2D>();
      for (var b : bands.reversed()) {
        if (b.end < ctx.getBounds().getMaxX() - 1) continue;
        var name = (b.zone.manual() ? "PIN " : "") + (b.zone.side() == Side.UPPER ? "H" : "L");
        String label = name + "   " + range(b, ctx);
        if (fm.stringWidth(label) + 18 >= b.end - b.start) label = name + " " + range(b, ctx).replace(" – ", "–");
        if (fm.stringWidth(label) + 18 >= b.end - b.start) label = name;
        int w = fm.stringWidth(label) + 12, h = fm.getHeight() + 4;
        int x = (int) b.end - w - 6;
        if (x <= b.start) continue; // Never place a label before the zone becomes known.
        int y = (int) Math.round(b.zone.side() == Side.UPPER ? b.top - h - 2 : b.bottom + 2);
        var rect = new Rectangle2D.Double(x, y, w, h);
        if (!ctx.getBounds().contains(rect) || placed.stream().anyMatch(r -> r.intersects(rect))) continue;
        placed.add(rect);
        g.setColor(alpha(ctx.getDefaults().getBackgroundColor(), 235));
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(b.zone.side() == Side.UPPER ? upper : lower);
        g.fillRoundRect(x, y + 1, 3, h - 2, 3, 3);
        g.setColor(ctx.getDefaults().getTextColor());
        g.drawString(label, x + 7, y + fm.getAscent() + 2);
      }
    } finally {
      g.dispose();
    }
  }
}
