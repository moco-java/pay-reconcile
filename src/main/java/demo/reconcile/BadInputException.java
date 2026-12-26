package demo.reconcile;

import java.util.List;

/** 账单里有读不懂的内容。宁可停下，也不跳过几行继续对。 */
class BadInputException extends RuntimeException {
    final List<String> problems;

    BadInputException(List<String> problems) {
        super(String.join("\n", problems));
        this.problems = problems;
    }
}
