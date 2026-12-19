package thezone;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.StringJoiner;

import thezone.ZoneEngine.Side;

/** Only stable chart keys and timestamps are stored in this study's invisible setting. */
record Pin(String scope, Side side, long start, long pickedAt) {
  static String chartKey(String symbol, String barSize) {
    if (symbol == null || symbol.isBlank() || barSize == null || barSize.isBlank()) return "";
    return Base64.getUrlEncoder().withoutPadding().encodeToString(
        (symbol + "\n" + barSize).getBytes(StandardCharsets.UTF_8));
  }

  static List<Pin> decode(String value) {
    var result = new ArrayList<Pin>();
    if (value == null || value.isBlank()) return result;
    for (String item : value.split(",")) {
      var fields = item.split(":", -1);
      if (fields.length != 4 || fields[0].isEmpty()) continue;
      try {
        result.add(new Pin(fields[0], Side.valueOf(fields[1]),
            Long.parseLong(fields[2]), Long.parseLong(fields[3])));
      } catch (IllegalArgumentException malformed) {
        // A malformed setting must not prevent other pins or automatic zones.
      }
    }
    return result;
  }

  static String encode(List<Pin> pins) {
    var result = new StringJoiner(",");
    for (var pin : pins) {
      result.add(pin.scope + ":" + pin.side + ":" + pin.start + ":" + pin.pickedAt);
    }
    return result.toString();
  }

  /** One label per anchor bar. Reclassifying a pin leaves all other pins alone. */
  static String update(String value, Pin pin, boolean remove) {
    var list = decode(value);
    list.removeIf(p -> p.scope.equals(pin.scope) && p.start == pin.start
        && (!remove || p.side == pin.side));
    if (!remove) list.add(pin);
    return encode(list);
  }
}
