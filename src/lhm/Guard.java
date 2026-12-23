package lhm;

/** Thrown when an OCL constraint is broken. The message starts with the OCL constraint name. */
class ConstraintViolationException extends RuntimeException {
    ConstraintViolationException(String message) { super(message); }
}

/** One helper for each kind of OCL constraint: pre, post and inv. */
final class Guard {
    private Guard() { }

    static void pre(boolean ok, String name)  { check(ok, name, "precondition"); }
    static void post(boolean ok, String name) { check(ok, name, "postcondition"); }
    static void inv(boolean ok, String name)  { check(ok, name, "invariant"); }

    private static void check(boolean ok, String name, String kind) {
        if (!ok) throw new ConstraintViolationException(name + " (" + kind + " failed)");
    }

    static boolean hasText(String s) { return s != null && !s.isBlank(); }
}
