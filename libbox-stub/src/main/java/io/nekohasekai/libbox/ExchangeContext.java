package io.nekohasekai.libbox;
public interface ExchangeContext {
    void onCancel(Runnable callback);
    void rawSuccess(byte[] result);
    void success(String result);
    void errorCode(int code);
    void errnoCode(int code);
}