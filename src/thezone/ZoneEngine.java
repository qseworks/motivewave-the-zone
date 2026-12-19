package thezone;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Chronological, closed-bar state. No platform dependency or trading logic. */
final class ZoneEngine {
  enum Side { UPPER, LOWER }
  enum Tie { EARLIEST, LATEST, UNIQUE }
  enum Break { CLOSE, WICK, NEVER }

  record Rules(int lookback, int confirmation, Tie tie, Break invalidation, int lifetime) {
    Rules {
      Objects.requireNonNull(tie);
      Objects.requireNonNull(invalidation);
      if (lookback < 2 || confirmation < 0 || lifetime < 0
          || (long) lookback + confirmation > Integer.MAX_VALUE) {
        throw new IllegalArgumentException("Invalid zone window");
      }
    }
  }

  record Bar(long start, long end, double high, double low, double close) {
    boolean valid() {
      return end > start && Double.isFinite(high) && Double.isFinite(low)
          && Double.isFinite(close) && low <= close && close <= high;
    }
    double extreme(Side side) { return side == Side.UPPER ? high : -low; }
  }

  // A zone is known on [from, until). Its bounds always come from ONE bar.
  record Zone(Side side, Bar anchor, long from, long until, boolean manual) {
    Zone {
      Objects.requireNonNull(side);
      if (!anchor.valid() || from < anchor.end() || until < from) {
        throw new IllegalArgumentException("Invalid zone or availability");
      }
    }

    boolean activeAt(long time) { return from <= time && time < until; }
    boolean overlaps(Bar bar) { return bar.high() >= anchor.low() && bar.low() <= anchor.high(); }

    static Zone pin(Side side, Bar anchor, long pickedAt) {
      return new Zone(side, anchor, Math.max(anchor.end(), pickedAt), Long.MAX_VALUE, true);
    }
  }

  private record Sample(long index, Bar bar) {}
  private final Rules rules;
  private final List<Zone> history = new ArrayList<>();
  private final Tracker upper = new Tracker(Side.UPPER);
  private final Tracker lower = new Tracker(Side.LOWER);
  private long count;
  private long lastEnd = Long.MIN_VALUE;

  ZoneEngine(Rules rules) { this.rules = Objects.requireNonNull(rules); }

  /** Feed only completed bars, once each in chart order. Bad data breaks the window. */
  void accept(Bar bar) {
    // A correction to an older bar requires a new replay, as the study already does.
    if (bar.end() <= lastEnd) return;
    lastEnd = bar.end();
    if (!bar.valid()) {
      // A bad close is observable only at this close. Preserve every prior decision.
      upper.reset(bar.end());
      lower.reset(bar.end());
      count = 0;
      return;
    }
    var sample = new Sample(count++, bar);
    upper.step(sample);
    lower.step(sample);
  }

  /** Immutable history plus any open projections. Later bars never mutate a prior result. */
  List<Zone> zones() {
    var all = new ArrayList<>(history);
    if (upper.active != null) all.add(upper.active);
    if (lower.active != null) all.add(lower.active);
    return List.copyOf(all);
  }

  private final class Tracker {
    private final Side side;
    private final ArrayDeque<Sample> window = new ArrayDeque<>();
    private Zone active;
    private long confirmedIndex;

    Tracker(Side side) { this.side = side; }

    void reset(long time) {
      finish(time);
      window.clear();
    }

    void finish(long time) {
      if (active != null && time > active.from()) {
        history.add(new Zone(side, active.anchor(), active.from(), time, false));
      }
      active = null;
    }

    void step(Sample current) {
      var bar = current.bar();
      long index = current.index();
      if (active != null) {
        boolean expired = rules.lifetime() > 0 && index - confirmedIndex >= rules.lifetime();
        double price = switch (rules.invalidation()) {
          case NEVER -> Double.NEGATIVE_INFINITY;
          case CLOSE -> side == Side.UPPER ? bar.close() : -bar.close();
          case WICK -> bar.extreme(side);
        };
        if (expired || price > active.anchor().extreme(side)) finish(bar.end());
      }

      // The trailing N bars through the candidate and its K subsequent bars
      // form one window. Monotonic queues make the entire replay linear.
      long candidate = index - rules.confirmation();
      long first = candidate - rules.lookback() + 1;
      while (!window.isEmpty() && window.getFirst().index() < first) window.removeFirst();
      double value = bar.extreme(side);
      while (!window.isEmpty()) {
        double last = window.getLast().bar().extreme(side);
        if (last > value || (last == value && rules.tie() != Tie.LATEST)) break;
        window.removeLast();
      }
      window.addLast(current);
      if (first < 0 || window.getFirst().index() != candidate) return;
      var anchor = window.getFirst().bar();
      if (rules.tie() == Tie.UNIQUE && window.size() > 1) {
        var it = window.iterator();
        it.next();
        if (it.next().bar().extreme(side) == anchor.extreme(side)) return;
      }

      // A new confirmed anchor replaces only the same side, at this close.
      finish(bar.end());
      active = new Zone(side, anchor, bar.end(), Long.MAX_VALUE, false);
      confirmedIndex = index;
    }
  }
}
