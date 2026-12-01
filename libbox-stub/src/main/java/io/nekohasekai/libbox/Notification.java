package io.nekohasekai.libbox;
public class Notification {
    private String identifier = "";
    private String typeName = "";
    private int typeID;
    private String title = "";
    private String subtitle = "";
    private String body = "";
    private String openURL = "";
    public String getIdentifier() { return identifier; }
    public String getTypeName() { return typeName; }
    public int getTypeID() { return typeID; }
    public String getTitle() { return title; }
    public String getSubtitle() { return subtitle; }
    public String getBody() { return body; }
    public String getOpenURL() { return openURL; }
}