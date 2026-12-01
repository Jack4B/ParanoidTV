package io.nekohasekai.libbox;
public class ConnectionOwner {
    private int userId;
    private String userName = "";
    private StringIterator androidPackageNames;
    public int getUserId() { return userId; }
    public void setUserId(int userId) { this.userId = userId; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public StringIterator getAndroidPackageNames() { return androidPackageNames; }
    public void setAndroidPackageNames(StringIterator names) { this.androidPackageNames = names; }
}