package io.nekohasekai.libbox;

public class CommandServer {
    public CommandServer(CommandServerHandler handler, PlatformInterface platformInterface) {}

    public void start() throws Exception {}

    public void close() throws Exception {}

    public void startOrReloadService(String configContent, OverrideOptions options) throws Exception {
        throw new UnsupportedOperationException(
            "Brak natywnego rdzenia libbox.aar. Skopiuj plik libbox.aar do app/libs/ i przebuduj APK."
        );
    }

    public void closeService() throws Exception {}

    public void setError(String message) {}

    public boolean needWIFIState() { return false; }

    public void pause() {}

    public void wake() {}

    public void writeMessage(int level, String message) {}
}
