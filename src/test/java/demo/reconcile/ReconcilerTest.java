package demo.reconcile;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static demo.reconcile.Diff.Kind.*;
import static demo.reconcile.Txn.Type.PAY;
import static demo.reconcile.Txn.Type.REFUND;
import static org.junit.jupiter.api.Assertions.*;

class ReconcilerTest {

    private static final LocalDateTime NOON = LocalDateTime.of(2026, 12, 25, 12, 0);

    private static Txn sys(String no, long cents) {
        return new Txn(0, PAY, no, "", cents, NOON);
    }

    private static Txn ch(String channelNo, String no, long cents) {
        return new Txn(0, PAY, no, channelNo, cents, NOON);
    }

    private static List<Diff.Kind> kinds(List<Txn> local, List<Txn> channel) {
        return Reconciler.run(local, channel, 10).diffs().stream().map(Diff::kind).toList();
    }

    @Test
    void 两边一样就没有差异() {
        Reconciler.Result r = Reconciler.run(List.of(sys("A", 100)), List.of(ch("1", "A", 100)), 10);
        assertEquals(1, r.matched());
        assertTrue(r.diffs().isEmpty());
    }

    @Test
    void 只有系统有是漏收_只有渠道有是多收() {
        assertEquals(List.of(MISSING, EXTRA), kinds(List.of(sys("A", 100)), List.of(ch("1", "B", 100))));
    }

    @Test
    void 金额差一分也要报() {
        Reconciler.Result r = Reconciler.run(List.of(sys("A", 100)), List.of(ch("1", "A", 99)), 10);
        assertEquals(AMOUNT, r.diffs().get(0).kind());
        assertEquals(-1, r.diffs().get(0).impactCents());
    }

    @Test
    void 客户付了两次_流水号不同_算重复收款() {
        Reconciler.Result r = Reconciler.run(List.of(sys("A", 100)), List.of(ch("1", "A", 100), ch("2", "A", 100)), 10);
        assertEquals(1, r.matched());
        assertEquals(List.of(DUP_CHANNEL), r.diffs().stream().map(Diff::kind).toList());
    }

    @Test
    void 账单同一行出现两次_流水号相同_不算客户付两次() {
        Reconciler.Result r = Reconciler.run(List.of(sys("A", 100)), List.of(ch("1", "A", 100), ch("1", "A", 100)), 10);
        assertTrue(r.diffs().isEmpty());
        assertEquals(1, r.repeatedLines().size());
        assertEquals(100, r.channelCents());
    }

    @Test
    void 流水号相同但金额不同_停下来不猜() {
        assertThrows(BadInputException.class,
                () -> Reconciler.run(List.of(), List.of(ch("1", "A", 100), ch("1", "A", 200)), 10));
    }

    @Test
    void 系统记了两次() {
        assertEquals(List.of(DUP_LOCAL), kinds(List.of(sys("A", 100), sys("A", 100)), List.of(ch("1", "A", 100))));
    }

    @Test
    void 付了两次且金额不同_先配金额相等的那笔() {
        Reconciler.Result r = Reconciler.run(List.of(sys("A", 100)), List.of(ch("1", "A", 50), ch("2", "A", 100)), 10);
        assertEquals(1, r.matched());
        assertEquals(List.of(DUP_CHANNEL), r.diffs().stream().map(Diff::kind).toList());
        assertEquals("1", r.diffs().get(0).channel().channelNo());
    }

    @Test
    void 退款和收款单号相同也不会串_叫法跟着变() {
        Txn refund = new Txn(0, REFUND, "A", "", 100, NOON);
        Reconciler.Result r = Reconciler.run(List.of(sys("A", 100), refund), List.of(ch("1", "A", 100)), 10);
        assertEquals(1, r.matched());
        assertEquals("漏退", r.diffs().get(0).label());
        assertEquals(100, r.diffs().get(0).impactCents());
    }

    @Test
    void 贴着零点的单边流水先算跨日待确认_边界() {
        assertEquals(EDGE, single("23:50:00", 10));
        assertEquals(MISSING, single("23:49:59", 10));
        assertEquals(EDGE, single("00:09:59", 10));
        assertEquals(MISSING, single("00:10:00", 10));
        assertEquals(MISSING, single("23:59:59", 0));
    }

    private static Diff.Kind single(String time, int edge) {
        Txn t = new Txn(0, PAY, "A", "", 1, LocalDateTime.parse("2026-12-25T" + time));
        return Reconciler.run(List.of(t), List.of(), edge).diffs().get(0).kind();
    }

    /** 随机造 2000 组账单：每一笔恰好出现一次，差异明细加起来正好等于两边相差的钱。 */
    @Test
    void 差的每一分钱都有出处() {
        Random rnd = new Random(20261227);
        for (int round = 0; round < 2000; round++) {
            List<Txn> local = new ArrayList<>();
            List<Txn> channel = new ArrayList<>();
            for (int i = rnd.nextInt(8); i > 0; i--) {
                local.add(random(rnd, ""));
            }
            for (int i = rnd.nextInt(8); i > 0; i--) {
                channel.add(random(rnd, "c" + i));
            }
            Reconciler.Result r = Reconciler.run(local, channel, 10);
            assertEquals(r.channelCents() - r.localCents(), r.diffs().stream().mapToLong(Diff::impactCents).sum());
            assertEquals(local.size(), r.matched() + r.diffs().stream().filter(d -> d.local() != null).count());
            assertEquals(channel.size(), r.matched() + r.diffs().stream().filter(d -> d.channel() != null).count());
        }
    }

    private static Txn random(Random rnd, String channelNo) {
        return new Txn(0, rnd.nextBoolean() ? PAY : REFUND, "N" + rnd.nextInt(4), channelNo, 1 + rnd.nextInt(3), NOON);
    }
}
