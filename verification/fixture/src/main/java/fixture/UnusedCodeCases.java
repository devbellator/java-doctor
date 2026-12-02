package fixture;

import java.io.Serializable;
import java.util.List;
import java.util.function.IntSupplier;

class UnusedCodeCases implements Serializable {
    private int parse(String value) { // expect UnusedPrivateMethod
        return Integer.parseInt(value);
    }

    private int parse(int value) {
        return Math.abs(value);
    }

    private int countdown(int value) { // expect UnusedPrivateMethod
        return value <= 0 ? 0 : countdown(value - 1);
    }

    int normalize(int value) {
        return parse(value);
    }

    private int readCount() {
        return 2;
    }

    IntSupplier counter() {
        return this::readCount;
    }

    static class Nested {
        int read(UnusedCodeCases owner) {
            return owner.fromNested();
        }
    }

    private int fromNested() {
        return 3;
    }

    @interface Callback {}

    @Callback
    private void onStartup() {}

    void invokeCallback() throws ReflectiveOperationException {
        getClass().getDeclaredMethod("onRefresh").invoke(this);
    }

    private void onRefresh() {}

    private Object readResolve() {
        return this;
    }

    private native void nativeEntryPoint();

    int readValues(int value, IntSupplier update) {
        int fallback = 17; // expect UnusedLocalVariable
        int attempts = 0; // expect UnusedLocalVariable
        attempts++;
        int receipt = update.getAsInt(); // expect UnusedLocalVariable
        int retained = value;
        return retained;
    }

    void intentionalBindings(Object input, List<String> rows, AutoCloseable scope, Runnable work) throws Exception {
        int ignoredResult = rows.size();
        if (input instanceof String text) work.run();
        for (String row : rows) work.run();
        try (AutoCloseable guard = scope) {
            work.run();
        }
    }
}
