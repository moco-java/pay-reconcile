package demo.reconcile;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 把结果写成三种样子：屏幕上的小结、给人看的网页、给财务用的表格。 */
final class Report {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static String yuan(long cents) {
        long abs = Math.abs(cents);
        return (cents < 0 ? "-" : "") + String.format("%,d.%02d", abs / 100, abs % 100);
    }

    static String summary(Reconciler.Result r) {
        StringBuilder sb = new StringBuilder();
        long explained = r.diffs().stream().mapToLong(Diff::impactCents).sum();
        sb.append("对上 ").append(r.matched()).append(" 笔，差异 ").append(r.diffs().size()).append(" 笔\n");
        Map<String, List<Diff>> byLabel = r.diffs().stream()
                .collect(Collectors.groupingBy(Diff::label, LinkedHashMap::new, Collectors.toList()));
        byLabel.forEach((label, of) -> sb.append("  ").append(label).append(' ').append(of.size()).append(" 笔，影响 ")
                .append(yuan(of.stream().mapToLong(Diff::impactCents).sum())).append(" 元（").append(of.get(0).kind().hint).append("）\n"));
        if (!r.repeatedLines().isEmpty()) {
            sb.append("  另有 ").append(r.repeatedLines().size()).append(" 行是渠道账单里重复出现的同一笔，已去掉，没有算两次\n");
        }
        sb.append("系统合计 ").append(yuan(r.localCents())).append("，渠道合计 ").append(yuan(r.channelCents()))
                .append("，相差 ").append(yuan(r.channelCents() - r.localCents())).append(" 元\n");
        sb.append("差异明细加起来 ").append(yuan(explained)).append(" 元，")
                .append(explained == r.channelCents() - r.localCents() ? "和相差的钱一致" : "和相差的钱对不上，这份结果不能用").append('\n');
        return sb.toString();
    }

    private record Col(String name, Function<Diff, String> value) {
    }

    private static final List<Col> COLS = List.of(
            new Col("差异", Diff::label),
            new Col("类型", d -> d.any().type().label),
            new Col("单号", d -> d.any().orderNo()),
            new Col("系统金额", d -> d.local() == null ? "" : yuan(d.local().cents())),
            new Col("渠道金额", d -> d.channel() == null ? "" : yuan(d.channel().cents())),
            new Col("影响", d -> yuan(d.impactCents())),
            new Col("时间", d -> d.any().time().format(TIME)),
            new Col("渠道流水号", d -> d.channel() == null ? "" : d.channel().channelNo()),
            new Col("在哪一行", d -> (d.local() == null ? "" : "系统第 " + d.local().line() + " 行 ")
                    + (d.channel() == null ? "" : "渠道第 " + d.channel().line() + " 行")));

    static String csv(Reconciler.Result r) {
        List<String> lines = new ArrayList<>();
        lines.add(String.join(",", COLS.stream().map(Col::name).toList()));
        for (Diff d : r.diffs()) {
            lines.add(String.join(",", COLS.stream().map(c -> csvCell(c.value().apply(d))).toList()));
        }
        return "\uFEFF" + String.join("\r\n", lines) + "\r\n";   // 带 BOM，Excel 双击打开不乱码
    }

    /** 单号来自外部，以 = + @ 开头会被 Excel 当公式执行，前面加单引号。金额的负号是我们自己写的，不动。 */
    private static String csvCell(String v) {
        if (v.matches("(?s)[=+@\\t\\r].*") || (v.startsWith("-") && !v.matches("-[\\d,]+\\.\\d\\d"))) {
            v = "'" + v;
        }
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    static String html(Reconciler.Result r) {
        StringBuilder sb = new StringBuilder("""
                <!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8"><title>对账结果</title>
                <meta name="viewport" content="width=device-width,initial-scale=1"><style>
                body{font:15px/1.6 -apple-system,"PingFang SC","Microsoft YaHei",sans-serif;margin:24px auto;max-width:1080px;padding:0 16px;color:#222}
                h1{font-size:22px}pre{background:#f6f7f9;padding:14px 16px;border-radius:8px;white-space:pre-wrap;font:inherit}
                .t{overflow-x:auto}table{border-collapse:collapse;width:100%}th,td{border-bottom:1px solid #e5e7eb;padding:8px 10px;text-align:left;white-space:nowrap}
                th{background:#f6f7f9}td:nth-child(4),td:nth-child(5),td:nth-child(6){text-align:right;font-variant-numeric:tabular-nums}
                </style></head><body><h1>对账结果</h1><pre>""");
        sb.append(esc(summary(r))).append("</pre><div class=\"t\"><table><tr>");
        COLS.forEach(c -> sb.append("<th>").append(c.name()).append("</th>"));
        sb.append("</tr>\n");
        for (Diff d : r.diffs()) {
            sb.append("<tr>");
            COLS.forEach(c -> sb.append("<td>").append(esc(c.value().apply(d))).append("</td>"));
            sb.append("</tr>\n");
        }
        return sb.append("</table></div></body></html>\n").toString();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
