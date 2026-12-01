package io.nekohasekai.libbox;

public interface PlatformInterface {
    boolean usePlatformAutoDetectInterfaceControl();
    void autoDetectInterfaceControl(int fd) throws Exception;
    int openTun(TunOptions options) throws Exception;
    boolean useProcFS();
    ConnectionOwner findConnectionOwner(
        int ipProtocol,
        String sourceAddress,
        int sourcePort,
        String destinationAddress,
        int destinationPort
    ) throws Exception;
    void startDefaultInterfaceMonitor(InterfaceUpdateListener listener) throws Exception;
    void closeDefaultInterfaceMonitor(InterfaceUpdateListener listener) throws Exception;
    NetworkInterfaceIterator getInterfaces() throws Exception;
    boolean underNetworkExtension();
    boolean includeAllNetworks();
    void clearDNSCache();
    WIFIState readWIFIState();
    LocalDNSTransport localDNSTransport();
    void sendNotification(Notification notification) throws Exception;
    void registerMyInterface(String name);
    void startNeighborMonitor(NeighborUpdateListener listener) throws Exception;
    void closeNeighborMonitor(NeighborUpdateListener listener) throws Exception;
    boolean usePlatformShell();
    void checkPlatformShell() throws Exception;
    ShellSession openShellSession(
        PlatformUser user,
        String command,
        StringIterator environ,
        String term,
        int rows,
        int cols
    ) throws Exception;
    PlatformUser lookupUser(String username) throws Exception;
    String lookupSFTPServer() throws Exception;
    String readSystemSSHHostKey() throws Exception;
    String tailscaleHostname();
    boolean usePlatformBridge();
    BridgeSession createBridge(BridgeOptions options) throws Exception;
}
