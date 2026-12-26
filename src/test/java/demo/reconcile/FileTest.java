package demo.reconcile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 从真实入口跑：读文件、写报告、看退出码。 */
class FileTest {

    private static final String SYS = "类型,单号,金额,时间\n";
    private static final String CH = "渠道流水号,类型,单号,金额,时间\n";
    private static final String T = ",2026-12-25 12:00:00\n";

    @TempDir
    Path dir;
    private String out;
    private String err;

    private int run(String sys, byte[] channel, String... more) throws Exception {
        Files.writeString(dir.resolve("s.csv"), sys);
        Files.write(dir.resolve("c.csv"), channel);
        String[] args = new String[3 + more.length];
        args[0] = dir.resolve("s.csv").toString();
        args[1] = dir.resolve("c.csv").toString();
        args[2] = dir.resolve("out").toString();
        System.arraycopy(more, 0, args, 3, more.length);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ByteArrayOutputStream e = new ByteArrayOutputStream();
        int code = Main.run(args, new PrintStream(o, true, StandardCharsets.UTF_8), new PrintStream(e, true, StandardCharsets.UTF_8));
        out = o.toString(StandardCharsets.UTF_8);
        err = e.toString(StandardCharsets.UTF_8);
        return code;
    }

    private int run(String sys, String channel) throws Exception {
        return run(sys, channel.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void 自带样例的结果() throws Exception {
        int code = run(Files.readString(Path.of("sample/系统流水.csv")), Files.readString(Path.of("sample/渠道账单.csv")));
        assertEquals(1, code);
        assertTrue(out.contains("对上 6 笔，差异 7 笔"), out);
        assertTrue(out.contains("漏收 1 笔，影响 -88.00") && out.contains("漏退 1 笔，影响 20.00"), out);
        assertTrue(out.contains("和相差的钱一致"), out);
        assertTrue(out.contains("另有 1 行是渠道账单里重复出现的同一笔"), out);
        assertTrue(Files.readString(dir.resolve("out/report.html")).contains("漏退"));
    }

    @Test
    void 全部对上退出码是0() throws Exception {
        assertEquals(0, run(SYS + "收款,A,1.00" + T, CH + "`1,收款,`A,1.00" + T));
    }

    @Test
    void 读不懂的行一次全报出来_不出结果() throws Exception {
        int code = run(SYS + "收款,A,1.005" + T + "付款,B,1.00" + T + "收款,,1.00" + T + "收款,D,-1.00" + T
                + "收款,4.2E+19,1.00" + T + "收款,F,1.00,2026-02-30 12:00:00\n", CH);
        assertEquals(2, code);
        for (int line = 2; line <= 7; line++) {
            assertTrue(err.contains("第 " + line + " 行"), "没报第 " + line + " 行：" + err);
        }
        assertFalse(Files.exists(dir.resolve("out")));
    }

    @Test
    void GBK账单_编码写错会停_写对能读_带BOM也能读() throws Exception {
        byte[] gbk = (CH + "1,收款,A,1.00" + T).getBytes(Charset.forName("GBK"));
        assertEquals(2, run(SYS + "收款,A,1.00" + T, gbk));
        assertTrue(err.contains("--charset"), err);
        assertEquals(0, run(SYS + "收款,A,1.00" + T, gbk, "--charset", "GBK"));
        assertEquals(0, run("\uFEFF" + SYS + "收款,A,1.00" + T, "\uFEFF" + CH + "1,收款,A,1.00" + T));
    }

    @Test
    void 最后一行没有换行_行号也要对() throws Exception {
        assertEquals(2, run(SYS + "收款,A,1.00" + T + "收款,B,x,2026-12-25 12:00:00", CH));
        assertTrue(err.contains("第 3 行"), err);
    }

    @Test
    void 缺列会说缺哪一列() throws Exception {
        assertEquals(2, run(SYS, SYS));
        assertTrue(err.contains("渠道账单缺少「渠道流水号」"), err);
    }

    @Test
    void 单号里的公式和网页代码不会被执行() throws Exception {
        assertEquals(1, run(SYS + "收款,=1+1,1.00" + T + "收款,<script>x</script>,1.00" + T, CH));
        assertTrue(Files.readString(dir.resolve("out/diff.csv")).contains("\"'=1+1\""));
        assertFalse(Files.readString(dir.resolve("out/report.html")).contains("<script>"));
    }

    @Test
    void 金额换算() {
        assertEquals(1, StatementReader.parseCents("0.01"));
        assertEquals(128000, StatementReader.parseCents("1,280.00"));
        assertEquals(1230, StatementReader.parseCents("12.3"));
        for (String bad : new String[]{"", "1.234", "1e3", "12,34", "-1", "１２"}) {
            assertThrows(IllegalArgumentException.class, () -> StatementReader.parseCents(bad), bad);
        }
    }

    @Test
    void 参数不对给出用法() throws Exception {
        assertEquals(2, run(SYS, CH.getBytes(StandardCharsets.UTF_8), "--edge", "abc"));
        assertTrue(err.contains("用法"));
    }
}
