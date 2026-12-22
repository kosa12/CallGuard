package io.github.kosamatyas.callguard.core;

/** One application stack frame. */
public record Frame(String className, String method, String file, int line) {

    public String simpleClassName() {
        String simple = className.substring(className.lastIndexOf('.') + 1);
        return simple;
    }

    public boolean sameMethod(Frame other) {
        return className.equals(other.className) && method.equals(other.method);
    }

    @Override
    public String toString() {
        return simpleClassName() + "." + method + "(" + file + ":" + line + ")";
    }
}
