package io.nekohasekai.libbox;
public interface LocalDNSTransport {
    boolean raw();
    void exchange(ExchangeContext ctx, byte[] message) throws Exception;
    void lookup(ExchangeContext ctx, String network, String domain) throws Exception;
}