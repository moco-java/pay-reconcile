package demo.reconcile;

import java.time.LocalDateTime;

/** 一行流水。金额单位是分；退款也写正数，方向由 type 决定。系统流水没有渠道流水号，channelNo 为空串。 */
record Txn(int line, Type type, String orderNo, String channelNo, long cents, LocalDateTime time) {

    enum Type {
        PAY("收款", 1), REFUND("退款", -1);

        final String label;
        final int sign;

        Type(String label, int sign) {
            this.label = label;
            this.sign = sign;
        }
    }

    /** 两边靠「类型 + 单号」对上。退款要用退款单号，一张订单可以退多次。 */
    String key() {
        return type + "|" + orderNo;
    }

    long signedCents() {
        return type.sign * cents;
    }
}
