package io.nekohasekai.libbox;
public interface CommandClientHandler {
    void connected();
    void disconnected(String message);
    void clearLogs();
    void writeLogs(LogIterator messageList);
    void setDefaultLogLevel(int level);
    void writeStatus(StatusMessage message);
    void writeGroups(OutboundGroupIterator message);
    void initializeClashMode(StringIterator modeList, String currentMode);
    void updateClashMode(String newMode);
    void writeConnectionEvents(ConnectionEvents events);
    void writeOutbounds(OutboundGroupItemIterator message);
}