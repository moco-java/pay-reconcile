package demo.reconcile;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class Main {

    private static final String USAGE = """
            用法：java -jar pay-reconcile.jar 系统流水.csv 渠道账单.csv 输出目录 [--charset GBK] [--edge 10]
              --charset  渠道账单的编码，默认 UTF-8；系统流水固定 UTF-8
              --edge     离零点几分钟以内的单边流水算「跨日待确认」，默认 10，0 表示不用
            退出码：0 全部对上，1 有差异，2 账单读不懂或参数不对（没有出结果）""";

    public static void main(String[] args) {
        System.exit(run(args, new PrintStream(System.out, true, StandardCharsets.UTF_8), new PrintStream(System.err, true, StandardCharsets.UTF_8)));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        List<String> files = new ArrayList<>();
        Charset charset = StandardCharsets.UTF_8;
        int edge = 10;
        try {
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--charset" -> charset = Charset.forName(args[++i]);
                    case "--edge" -> edge = Integer.parseInt(args[++i]);
                    default -> files.add(args[i]);
                }
            }
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
            files.clear();
        }
        if (files.size() != 3 || edge < 0) {
            err.println(USAGE);
            return 2;
        }
        try {
            Reconciler.Result r = Reconciler.run(
                    StatementReader.read(Path.of(files.get(0)), StandardCharsets.UTF_8, false),
                    StatementReader.read(Path.of(files.get(1)), charset, true), edge);
            Path dir = Files.createDirectories(Path.of(files.get(2)));
            Files.writeString(dir.resolve("report.html"), Report.html(r));
            Files.writeString(dir.resolve("diff.csv"), Report.csv(r));
            out.print(Report.summary(r));
            out.println("明细：" + dir.resolve("report.html") + "，" + dir.resolve("diff.csv"));
            return r.diffs().isEmpty() ? 0 : 1;
        } catch (BadInputException e) {
            err.println("没有对账，先处理这些问题：");
            e.problems.forEach(p -> err.println("  " + p));
            return 2;
        } catch (IOException e) {
            err.println("文件打不开：" + e);
            return 2;
        }
    }
}
