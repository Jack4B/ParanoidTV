package io.nekohasekai.libbox;
public interface TunOptions {
    int getMtu();
    RoutePrefixIterator getInet4Address();
    RoutePrefixIterator getInet6Address();
    boolean getAutoRoute();
    StringIterator getDnsServerAddress();
    RoutePrefixIterator getInet4RouteAddress();
    RoutePrefixIterator getInet6RouteAddress();
    RoutePrefixIterator getInet4RouteExcludeAddress();
    RoutePrefixIterator getInet6RouteExcludeAddress();
    RoutePrefixIterator getInet4RouteRange();
    RoutePrefixIterator getInet6RouteRange();
    StringIterator getIncludePackage();
    StringIterator getExcludePackage();
    boolean isHTTPProxyEnabled();
    String getHTTPProxyServer();
    int getHTTPProxyServerPort();
    StringIterator getHTTPProxyBypassDomain();
}