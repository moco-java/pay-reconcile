package demo.reconcile;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Reconciler {

    record Result(int matched, List<Diff> diffs, List<Txn> repeatedLines, long localCents, long channelCents) {
    }

    /** @param edgeMinutes 离零点多少分钟以内的单边流水，先算「跨日待确认」 */
    static Result run(List<Txn> local, List<Txn> channelRaw, int edgeMinutes) {
        List<Txn> repeated = new ArrayList<>();
        List<Txn> channel = dropRepeatedLines(channelRaw, repeated);

        Map<String, List<Txn>> localByKey = group(local);
        Map<String, List<Txn>> channelByKey = group(channel);
        Map<String, Boolean> keys = new LinkedHashMap<>();
        localByKey.keySet().forEach(k -> keys.put(k, true));
        channelByKey.keySet().forEach(k -> keys.put(k, true));

        int matched = 0;
        List<Diff> diffs = new ArrayList<>();
        for (String key : keys.keySet()) {
            List<Txn> ls = localByKey.getOrDefault(key, new ArrayList<>());
            List<Txn> cs = channelByKey.getOrDefault(key, new ArrayList<>());
            if (cs.isEmpty()) {
                diffs.add(oneSided(Diff.Kind.MISSING, ls.remove(0), null, edgeMinutes));
            } else if (ls.isEmpty()) {
                diffs.add(oneSided(Diff.Kind.EXTRA, null, cs.remove(0), edgeMinutes));
            } else {
                Txn[] pair = takeBestPair(ls, cs);
                if (pair[0].cents() == pair[1].cents()) {
                    matched++;
                } else {
                    diffs.add(new Diff(Diff.Kind.AMOUNT, pair[0], pair[1]));
                }
            }
            cs.forEach(c -> diffs.add(new Diff(Diff.Kind.DUP_CHANNEL, null, c)));
            ls.forEach(l -> diffs.add(new Diff(Diff.Kind.DUP_LOCAL, l, null)));
        }
        diffs.sort(Comparator.comparing(Diff::kind));   // 稳定排序，同类保持账单里的先后
        return new Result(matched, diffs, repeated, sum(local), sum(channel));
    }

    /**
     * 渠道流水号相同 = 同一笔钱在账单里出现两次（重复导出、两份账单有重叠），不是客户付了两次，去掉再对。
     * 流水号相同但内容不同，说明账单本身有问题，不能猜。
     */
    private static List<Txn> dropRepeatedLines(List<Txn> rows, List<Txn> repeated) {
        Map<String, Txn> seen = new HashMap<>();
        List<Txn> kept = new ArrayList<>();
        for (Txn t : rows) {
            Txn first = seen.putIfAbsent(t.channelNo(), t);
            if (first == null) {
                kept.add(t);
            } else if (first.key().equals(t.key()) && first.cents() == t.cents()) {
                repeated.add(t);
            } else {
                throw new BadInputException(List.of("渠道账单第 " + first.line() + " 行和第 " + t.line()
                        + " 行流水号相同（" + t.channelNo() + "），内容却不一样"));
            }
        }
        return kept;
    }

    /** 同一单号有多行时，先配金额相等的，免得把「付了两次」误报成「金额不一致」。 */
    private static Txn[] takeBestPair(List<Txn> ls, List<Txn> cs) {
        for (Txn l : ls) {
            for (Txn c : cs) {
                if (l.cents() == c.cents()) {
                    ls.remove(l);
                    cs.remove(c);
                    return new Txn[]{l, c};
                }
            }
        }
        return new Txn[]{ls.remove(0), cs.remove(0)};
    }

    private static Diff oneSided(Diff.Kind kind, Txn local, Txn channel, int edgeMinutes) {
        LocalTime t = (local != null ? local : channel).time().toLocalTime();
        int second = t.toSecondOfDay();
        int edge = edgeMinutes * 60;
        boolean nearMidnight = second < edge || second >= 24 * 3600 - edge;
        return new Diff(nearMidnight ? Diff.Kind.EDGE : kind, local, channel);
    }

    private static Map<String, List<Txn>> group(List<Txn> rows) {
        Map<String, List<Txn>> m = new LinkedHashMap<>();
        rows.forEach(t -> m.computeIfAbsent(t.key(), k -> new ArrayList<>()).add(t));
        return m;
    }

    private static long sum(List<Txn> rows) {
        return rows.stream().mapToLong(Txn::signedCents).sum();
    }
}
