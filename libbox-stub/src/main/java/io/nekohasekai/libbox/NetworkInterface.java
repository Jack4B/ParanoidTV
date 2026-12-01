package io.nekohasekai.libbox;
public class NetworkInterface {
    private String name = "";
    private StringIterator dnsServer;
    private int type;
    private int index;
    private int mtu;
    private StringIterator addresses;
    private int flags;
    private boolean metered;
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public StringIterator getDnsServer() { return dnsServer; }
    public void setDnsServer(StringIterator dnsServer) { this.dnsServer = dnsServer; }
    public int getType() { return type; }
    public void setType(int type) { this.type = type; }
    public int getIndex() { return index; }
    public void setIndex(int index) { this.index = index; }
    public int getMtu() { return mtu; }
    public void setMtu(int mtu) { this.mtu = mtu; }
    public StringIterator getAddresses() { return addresses; }
    public void setAddresses(StringIterator addresses) { this.addresses = addresses; }
    public int getFlags() { return flags; }
    public void setFlags(int flags) { this.flags = flags; }
    public boolean getMetered() { return metered; }
    public void setMetered(boolean metered) { this.metered = metered; }
}