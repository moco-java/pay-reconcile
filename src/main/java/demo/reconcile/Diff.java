package demo.reconcile;

/** 一条差异。只有一边有的，另一边为 null。 */
record Diff(Kind kind, Txn local, Txn channel) {

    enum Kind {
        MISSING("漏收", "系统有这笔，渠道没有"),
        EXTRA("多收", "渠道有这笔，系统没有"),
        DUP_CHANNEL("重复收款", "同一张单在渠道走了不止一次"),
        AMOUNT("金额不一致", "两边都有，金额不同"),
        DUP_LOCAL("重复记账", "同一张单在系统里记了不止一次"),
        EDGE("跨日待确认", "只有一边有，但时间贴着零点，先和前后一天的账单对一下");

        final String label;
        final String hint;

        Kind(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }
    }

    Txn any() {
        return local != null ? local : channel;
    }

    /** 退款的叫法跟着变：漏收 → 漏退，重复收款 → 重复退款。 */
    String label() {
        return any().type() == Txn.Type.REFUND ? kind.label.replace('收', '退') : kind.label;
    }

    /** 这条差异让「渠道合计 − 系统合计」变了多少分。 */
    long impactCents() {
        return (channel == null ? 0 : channel.signedCents()) - (local == null ? 0 : local.signedCents());
    }
}
