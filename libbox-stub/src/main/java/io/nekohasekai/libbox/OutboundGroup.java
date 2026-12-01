package io.nekohasekai.libbox;
public interface OutboundGroup {
    String getTag();
    String getType();
    String getSelected();
    OutboundGroupItemIterator getItems();
}