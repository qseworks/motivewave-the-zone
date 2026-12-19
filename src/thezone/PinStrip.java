package thezone;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import com.motivewave.platform.sdk.common.DrawContext;
import com.motivewave.platform.sdk.draw.Figure;

/** A visible, narrow target for the study menu even before any automatic zone exists. */
final class PinStrip extends Figure {
  private static final int HEIGHT = 18;
  private final boolean nearTop;

  PinStrip(boolean nearTop) { this.nearTop = nearTop; }

  // onClick supplies a point but no DrawContext. Keep it only for this displayed figure.
  private volatile DrawContext context;
  DrawContext contextAt(Point point) {
    var ctx = context;
    return ctx != null && point != null && area(ctx).contains(point) ? ctx : null;
  }

  private Rectangle area(DrawContext ctx) {
    var r = ctx.getBounds();
    int height = Math.min(r.height, HEIGHT);
    int offset = nearTop ? Math.min(29, r.height - height) : r.height - height;
    return new Rectangle(r.x, r.y + offset, r.width, height);
  }

  @Override public boolean isVisible(DrawContext ctx) { return true; }
  @Override public void layout(DrawContext ctx) { setBounds(area(ctx)); context = ctx; }
  @Override public boolean contains(double x, double y, DrawContext ctx) { return area(ctx).contains(x, y); }

  @Override public String getPopupMessage(double x, double y, DrawContext ctx) {
    return "Click for upper or Shift-click for lower on a closed bar. Repeat to remove or right-click for the menu.";
  }

  @Override public void draw(Graphics2D graphics, DrawContext ctx) {
    Graphics2D g = (Graphics2D) graphics.create();
    try {
      var r = area(ctx);
      var d = ctx.getDefaults();
      g.clip(r);
      var bg = d.getBackgroundColor();
      var fg = d.getTextColor();
      g.setColor(new Color(bg.getRed(), bg.getGreen(), bg.getBlue(), 205));
      g.fill(r);
      g.setColor(new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 55));
      g.drawLine(r.x, r.y, r.x + r.width, r.y);
      g.setFont(d.getFont().deriveFont(11f));
      g.setColor(fg);
      String text = "The Zone    ·    Click for upper    ·    Shift-click for lower    ·    Repeat to unpin";
      if (g.getFontMetrics().stringWidth(text) + 12 > r.width) text = "The Zone    ·    Click upper    /    Shift-click lower";
      g.drawString(text, r.x + 8, r.y + 13);
    } finally {
      g.dispose();
    }
  }
}
