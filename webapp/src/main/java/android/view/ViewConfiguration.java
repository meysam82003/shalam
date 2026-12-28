package android.view;
public final class ViewConfiguration {
    private int slop;
    public static ViewConfiguration get(android.content.Context c) {
        ViewConfiguration config=new ViewConfiguration();
        config.slop=Math.round(8*c.getResources().getDisplayMetrics().density);
        return config;
    }
    public int getScaledTouchSlop(){return slop;}
}
