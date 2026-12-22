package io.github.kosa12.callguard.core.model;

/** One application stack frame. */
public record Frame(String className, String method, String file, int line) {

    public String simpleClassName() {
        return className.substring(className.lastIndexOf('.') + 1);
    }

    public boolean sameMethod(Frame other) {
        return className.equals(other.className) && method.equals(other.method);
    }

    @Override
    public String toString() {
        return simpleClassName() + "." + method + "(" + file + ":" + line + ")";
    }
}
