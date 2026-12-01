package io.nekohasekai.libbox;
public class CommandClient {
    public CommandClient(CommandClientHandler handler, CommandClientOptions options) {}
    public void connect() throws Exception {}
    public void disconnect() throws Exception {}
    public void serviceReload() throws Exception {}
    public void urlTest(String groupTag) throws Exception {}
    public void selectOutbound(String groupTag, String outboundTag) throws Exception {}
}