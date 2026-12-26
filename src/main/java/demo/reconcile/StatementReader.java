package demo.reconcile;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;

final class StatementReader {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    /** @param channel true = 渠道账单，必须有「渠道流水号」列 */
    static List<Txn> read(Path file, Charset charset, boolean channel) throws IOException {
        String name = channel ? "渠道账单" : "系统流水";
        List<String> problems = new ArrayList<>();
        List<Txn> rows = new ArrayList<>();
        // newDecoder 遇到不认识的字节会报错；直接用 charset 读会悄悄变成乱码
        try (BufferedReader in = new BufferedReader(new InputStreamReader(Files.newInputStream(file), charset.newDecoder()))) {
            skipBom(in);
            CSVParser csv = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true)
                    .setIgnoreEmptyLines(true).build().parse(in);
            List<String> need = new ArrayList<>(List.of("类型", "单号", "金额", "时间"));
            if (channel) {
                need.add("渠道流水号");
            }
            for (String col : need) {
                if (!csv.getHeaderMap().containsKey(col)) {
                    problems.add(name + "缺少「" + col + "」这一列");
                }
            }
            if (!problems.isEmpty()) {
                throw new BadInputException(problems);
            }
            for (CSVRecord r : csv) {
                int line = (int) csv.getCurrentLineNumber();
                try {
                    rows.add(parse(r, line, channel));
                } catch (IllegalArgumentException e) {
                    problems.add(name + "第 " + line + " 行：" + e.getMessage());
                }
            }
        } catch (CharacterCodingException e) {
            throw new BadInputException(List.of(name + "不是 " + charset + " 编码，换 --charset GBK 或 UTF-8 再试"));
        }
        if (!problems.isEmpty()) {
            throw new BadInputException(problems);
        }
        return rows;
    }

    private static Txn parse(CSVRecord r, int line, boolean channel) {
        String type = cell(r, "类型");
        Txn.Type t = null;
        for (Txn.Type x : Txn.Type.values()) {
            if (x.label.equals(type)) {
                t = x;
            }
        }
        if (t == null) {
            throw new IllegalArgumentException("类型只能是「收款」或「退款」，现在是「" + type + "」");
        }
        String orderNo = required(r, "单号");
        String channelNo = channel ? required(r, "渠道流水号") : "";
        LocalDateTime time;
        try {
            time = LocalDateTime.parse(cell(r, "时间"), TIME);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("时间要写成 2026-12-26 09:30:00，现在是「" + cell(r, "时间") + "」");
        }
        return new Txn(line, t, orderNo, channelNo, parseCents(cell(r, "金额")), time);
    }

    /** 元 → 分。超过两位小数、负数、科学计数法都不收，不替人四舍五入。 */
    static long parseCents(String s) {
        if (!s.matches("(\\d{1,3}(,\\d{3})+|\\d{1,12})(\\.\\d{1,2})?")) {
            throw new IllegalArgumentException("金额看不懂：「" + s + "」（要正数，最多两位小数）");
        }
        return new BigDecimal(s.replace(",", "")).movePointRight(2).longValueExact();
    }

    private static String required(CSVRecord r, String col) {
        String v = cell(r, col);
        if (v.isEmpty()) {
            throw new IllegalArgumentException("「" + col + "」是空的");
        }
        // Excel 会把长数字存成 4.2E+19，后几位已经丢了，对不回来
        if (v.matches("\\d(\\.\\d+)?[eE]\\+?\\d+")) {
            throw new IllegalArgumentException("「" + col + "」被 Excel 改成了科学计数法（" + v + "），请重新导出原始账单");
        }
        return v;
    }

    /** 有的账单为了防 Excel 改数字，会在前面加反引号或制表符。 */
    private static String cell(CSVRecord r, String col) {
        String v = r.isSet(col) ? r.get(col).strip() : "";
        return v.startsWith("`") ? v.substring(1).strip() : v;
    }

    private static void skipBom(BufferedReader in) throws IOException {
        in.mark(1);
        if (in.read() != '\uFEFF') {
            in.reset();
        }
    }
}
