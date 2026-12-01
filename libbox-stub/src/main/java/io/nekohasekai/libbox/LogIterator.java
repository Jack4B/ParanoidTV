package io.nekohasekai.libbox;
public interface LogIterator {
    boolean hasNext();
    LogEntry next();
}