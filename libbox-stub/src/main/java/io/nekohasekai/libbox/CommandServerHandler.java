package io.nekohasekai.libbox;
public interface CommandServerHandler {
    void serviceStop() throws Exception;
    void serviceReload() throws Exception;
    int connectSSHAgent();
    SystemProxyStatus getSystemProxyStatus();
    void setSystemProxyEnabled(boolean isEnabled) throws Exception;
    void writeDebugMessage(String message);
    void triggerNativeCrash();
}