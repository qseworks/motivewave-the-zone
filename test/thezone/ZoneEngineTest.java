package thezone;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import thezone.ZoneEngine.Bar;
import thezone.ZoneEngine.Break;
import thezone.ZoneEngine.Rules;
import thezone.ZoneEngine.Side;
import thezone.ZoneEngine.Tie;
import thezone.ZoneEngine.Zone;

final class ZoneEngineTest {
  private static int checks;
  private static final Rules SHORT = new Rules(3, 0, Tie.EARLIEST, Break.CLOSE, 0);
  private static final long MINUTE = 60_000;

  static void check(boolean ok, String message) {
    checks++;
    if (!ok) throw new AssertionError(message);
  }

  static List<Bar> wheat() throws IOException {
    var result = new ArrayList<Bar>();
    for (var row : Files.readAllLines(Path.of("test/fixtures/TZ_SYNTHETIC.csv")).subList(1, 8)) {
      var f = row.split(",");
      long start = LocalDateTime.parse(f[0] + "T" + f[1]).toInstant(ZoneOffset.UTC).toEpochMilli();
      result.add(new Bar(start, start + MINUTE, Double.parseDouble(f[3]),
          Double.parseDouble(f[4]), Double.parseDouble(f[5])));
    }
    return result;
  }

  private static Bar bar(int i, int high, int low, double close) {
    return new Bar(i * MINUTE, (i + 1) * MINUTE, high, low, close);
  }

  private static Zone active(List<Zone> zones, Side side, long time) {
    Zone found = null;
    for (var z : zones) {
      if (z.side() == side && z.activeAt(time)) {
        if (found != null) throw new AssertionError("simultaneous automatic zones on one side");
        found = z;
      }
    }
    return found;
  }

  private static List<Zone> replay(Rules r, List<Bar> bars) {
    var engine = new ZoneEngine(r);
    bars.forEach(engine::accept);
    return engine.zones();
  }

  private static void example() throws IOException {
    var bars = wheat();
    var engine = new ZoneEngine(SHORT);
    check(engine.zones().isEmpty(), "empty chart");
    engine.accept(bars.get(0));
    engine.accept(bars.get(1));
    check(engine.zones().isEmpty(), "incomplete window");
    engine.accept(bars.get(2));
    var upper = engine.zones().getFirst();
    check(upper.side() == Side.UPPER && upper.anchor().low() == 343 && upper.anchor().high() == 354,
        "Wheat single-bar range");
    check(!upper.activeAt(bars.get(2).end() - 1) && upper.activeAt(bars.get(2).end()), "no backfill");
    engine.accept(bars.get(3));
    engine.accept(bars.get(4));
    var lower = active(engine.zones(), Side.LOWER, bars.get(4).end());
    check(lower != null && lower.anchor().low() == 320 && lower.anchor().high() == 342, "low-bar range");
    check(!upper.overlaps(bars.get(4)), "price moves clear");
    engine.accept(bars.get(5));
    engine.accept(bars.get(6));
    check(upper.overlaps(bars.get(6)) && lower.overlaps(bars.get(6)), "partial return to both ranges");
    check(upper.equals(active(engine.zones(), Side.UPPER, bars.get(6).end())), "retest retained");
    check(upper.overlaps(new Bar(0, 1, 343, 340, 342)), "edge touch counts");
    check(!upper.overlaps(new Bar(0, 1, 360, 355, 357)), "gap over range is not a touch");

    var wait = new Rules(3, 2, Tie.EARLIEST, Break.CLOSE, 0);
    check(replay(wait, bars.subList(0, 4)).isEmpty(), "await both later closes");
    var confirmed = replay(wait, bars);
    check(active(confirmed, Side.UPPER, bars.get(4).end() - 1) == null, "no early confirmation");
    check(active(confirmed, Side.UPPER, bars.get(4).end()).anchor().equals(bars.get(2)), "source retained");
    check(active(confirmed, Side.LOWER, bars.get(6).end()).anchor().equals(bars.get(4)), "delayed low");
    check(replay(new Rules(126, 3, Tie.EARLIEST, Break.CLOSE, 0), bars).isEmpty(), "default warm-up");
    System.out.println("Wheat replay: upper 343–354, lower 320–342, both revisited by bar 7");
  }

  private static void policies() {
    var bars = List.of(bar(0, 8, 4, 5), bar(1, 9, 4, 6), bar(2, 10, 2, 7),
        bar(3, 10, 2, 8), bar(4, 9, 3, 6), bar(5, 11, 4, 9), bar(6, 12, 3, 12));
    for (var side : Side.values()) {
      var first = replay(new Rules(3, 1, Tie.EARLIEST, Break.NEVER, 0), bars);
      var last = replay(new Rules(3, 1, Tie.LATEST, Break.NEVER, 0), bars);
      var strict = replay(new Rules(3, 1, Tie.UNIQUE, Break.NEVER, 0), bars);
      long t = bars.get(4).end();
      check(active(first, side, t).anchor().equals(bars.get(2)), "first wins");
      check(active(last, side, t).anchor().equals(bars.get(3)), "last wins");
      check(active(strict, side, t) == null, "reject ties");
      check(active(last, side, bars.get(3).end()) == null, "later tie blocks earlier anchor");
    }
    var held = replay(new Rules(3, 1, Tie.EARLIEST, Break.CLOSE, 0), bars);
    var wick = replay(new Rules(3, 1, Tie.EARLIEST, Break.WICK, 0), bars);
    check(active(held, Side.UPPER, bars.get(5).end()) != null, "wick is not a close");
    check(active(wick, Side.UPPER, bars.get(5).end()) == null, "wick invalidation");
    check(active(held, Side.UPPER, bars.get(6).end()) == null, "close invalidation");
    check(active(held, Side.LOWER, bars.get(6).end()) != null, "independent sides");
    var expiry = replay(new Rules(3, 1, Tie.EARLIEST, Break.NEVER, 2), bars);
    check(active(expiry, Side.LOWER, bars.get(5).end() - 1) != null, "before expiry");
    check(active(expiry, Side.LOWER, bars.get(5).end()) == null, "expires after two later closes");
    var replacement = replay(new Rules(3, 0, Tie.EARLIEST, Break.NEVER, 0), bars);
    check(active(replacement, Side.UPPER, bars.get(5).end() - 1).anchor().equals(bars.get(2)), "history retained");
    check(active(replacement, Side.UPPER, bars.get(5).end()).anchor().equals(bars.get(5)), "supersession");
    check(active(replacement, Side.LOWER, bars.get(2).end()).anchor().equals(bars.get(2)), "outside bar both");

    var flat = replay(SHORT, List.of(bar(0, -4, -7, -5), bar(1, -3, -4, -4), bar(2, -1, -1, -1)));
    check(flat.size() == 1 && flat.getFirst().anchor().low() == -1, "negative prices and zero height");
    var bad = new ZoneEngine(SHORT);
    bars.subList(0, 3).forEach(bad::accept);
    bad.accept(bar(3, 9, 1, Double.NaN));
    check(active(bad.zones(), Side.UPPER, bars.get(2).end()) != null, "bad data cannot rewrite a prior close");
    check(active(bad.zones(), Side.LOWER, bars.get(3).end() - 1) != null, "prior zone lasts until bad close");
    check(active(bad.zones(), Side.UPPER, bars.get(3).end()) == null, "bad close ends current zone");
    bad.accept(bars.get(4));
    check(active(bad.zones(), Side.UPPER, bars.get(4).end()) == null, "bad bar resets warm-up");
  }

  // Independent slow reference scans each candidate's full comparison window.
  // Compare both sides after every close against a streaming replay AND final history.
  private static void prefixes() {
    var random = new Random(4542);
    var bars = new ArrayList<Bar>();
    for (int i = 0; i < 260; i++) {
      int close = random.nextInt(11) - 5;
      bars.add(bar(i, close + random.nextInt(5), close - random.nextInt(5), close));
    }
    for (var tie : Tie.values()) for (var br : Break.values()) {
      for (int wait : new int[]{0, 1, 4}) for (int life : new int[]{0, 5}) {
        var r = new Rules(7, wait, tie, br, life);
        var full = replay(r, bars);
        for (var side : Side.values()) {
          var stream = new ZoneEngine(r);
          Bar expected = null;
          int at = -1;
          for (int i = 0; i < bars.size(); i++) {
            var bar = bars.get(i);
            stream.accept(bar);
            if (expected != null) {
              boolean broken = switch (br) {
                case NEVER -> false;
                case CLOSE -> side == Side.UPPER ? bar.close() > expected.high() : bar.close() < expected.low();
                case WICK -> side == Side.UPPER ? bar.high() > expected.high() : bar.low() < expected.low();
              };
              if (broken || (life != 0 && i - at >= life)) expected = null;
            }
            int k = i - wait, start = k + 1 - r.lookback();
            if (start >= 0) {
              var candidate = bars.get(k);
              boolean wins = true;
              for (int j = start; j <= i; j++) {
                if (j == k) continue;
                var other = bars.get(j);
                int cmp = side == Side.UPPER ? Double.compare(other.high(), candidate.high())
                    : Double.compare(candidate.low(), other.low());
                if (cmp > 0 || (cmp == 0 && (tie == Tie.UNIQUE || (tie == Tie.EARLIEST ? j < k : j > k)))) {
                  wins = false;
                }
              }
              if (wins) { expected = candidate; at = i; }
            }
            var seen = active(stream.zones(), side, bar.end());
            var finalView = active(full, side, bar.end());
            check(expected == null ? seen == null : seen != null && seen.anchor().equals(expected)
                && seen.from() == bars.get(at).end(), "oracle disagreement");
            check(seen == null ? finalView == null : finalView != null && seen.anchor().equals(finalView.anchor())
                && seen.from() == finalView.from(), "later bars changed past availability");
          }
        }
      }
    }
    System.out.println("Prefix invariance: 54 configurations × 260 closes × 2 sides");
  }

  public static void main(String[] args) throws IOException {
    example();
    policies();
    prefixes();
    System.out.println("Engine checks passed: " + checks);
  }
}
