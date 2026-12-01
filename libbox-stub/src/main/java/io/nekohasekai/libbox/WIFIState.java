package io.nekohasekai.libbox;
public class WIFIState {
    private final String ssid;
    private final String bssid;
    public WIFIState(String ssid, String bssid) {
        this.ssid = ssid;
        this.bssid = bssid;
    }
    public String getSSID() { return ssid; }
    public String getBSSID() { return bssid; }
}