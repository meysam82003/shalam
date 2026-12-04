package android.net;

public final class NetworkInfo {
    @org.teavm.jso.JSBody(script = "return navigator.onLine !== false;")
    public static native boolean connected();
    public boolean isConnected() { return connected(); }
}
