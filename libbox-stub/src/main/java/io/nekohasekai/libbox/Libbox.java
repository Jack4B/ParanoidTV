package io.nekohasekai.libbox;

public final class Libbox {
    public static final int InterfaceTypeWIFI = 0;
    public static final int InterfaceTypeCellular = 1;
    public static final int InterfaceTypeEthernet = 2;
    public static final int InterfaceTypeOther = 3;

    public static final int CommandStatus = 1;
    public static final int CommandGroup = 2;
    public static final int CommandLog = 3;
    public static final int CommandClashMode = 4;
    public static final int CommandConnections = 5;

    private Libbox() {}

    public static void setLocale(String locale) {}

    public static void setup(SetupOptions options) throws Exception {}

    public static StringBox version() {
        return new StringBox("stub-no-native-libbox");
    }

    public static CommandClient newStandaloneCommandClient() {
        return new CommandClient(null, new CommandClientOptions());
    }

    public static void startWireproxyBridge(String configJson) throws Exception {
        throw new UnsupportedOperationException(
            "Native libbox.aar is not bundled in this build. Place libbox.aar in app/libs/ and rebuild."
        );
    }

    public static void stopWireproxyBridge() throws Exception {}

    public static StringBox wireproxyLog() {
        return new StringBox("");
    }
}
