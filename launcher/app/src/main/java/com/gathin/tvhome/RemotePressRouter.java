package com.gathin.tvhome;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Pure per-stroke ownership: a remapped press is consumed as a pair and launches once on release. */
final class RemotePressRouter {
    static final int DOWN = 0, UP = 1;
    static final class Decision {
        final boolean consumed;
        final String launch;
        Decision(boolean consumed, String launch) { this.consumed = consumed; this.launch = launch; }
    }
    private static final class Press {
        final String rule, target;
        Press(String rule, String target) { this.rule = rule; this.target = target; }
    }
    private final Map<String, Press> active = new LinkedHashMap<>();
    private final Map<String, Long> released = new LinkedHashMap<>();

    Decision handle(int action, int device, int code, int scan, long downTime,
                    long eventTime, int repeat, boolean canceled, String rule, String target) {
        String stroke = device + ":" + code + ":" + scan + ":" + downTime;
        boolean mapped = rule != null && target != null && !target.isEmpty();
        Iterator<Map.Entry<String, Long>> old = released.entrySet().iterator();
        while (old.hasNext()) {
            long time = old.next().getValue();
            if (eventTime >= time && eventTime - time > 1000) old.remove();
        }
        if (action == DOWN) {
            if (released.containsKey(stroke)) return new Decision(true, null);
            if (active.containsKey(stroke)) return new Decision(true, null);
            if (!mapped || repeat != 0) return new Decision(false, null);
            active.put(stroke, new Press(rule, target));
            trim(active, 32);
            return new Decision(true, null);
        }
        if (action != UP) return new Decision(false, null);
        Press owned = active.remove(stroke);
        boolean consumed = owned != null || released.containsKey(stroke);
        if (consumed) {
            released.put(stroke, eventTime);
            trim(released, 16);
        }
        String launch = owned != null && mapped && !canceled
                && owned.rule.equals(rule) && owned.target.equals(target) ? owned.target : null;
        return new Decision(consumed, launch);
    }

    void clear() { active.clear(); released.clear(); }
    private static <T> void trim(Map<String, T> values, int limit) {
        while (values.size() > limit) values.remove(values.keySet().iterator().next());
    }
}
