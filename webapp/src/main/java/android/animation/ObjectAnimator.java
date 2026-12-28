package android.animation;
import android.view.View;

public final class ObjectAnimator extends ValueAnimator {
    public static ObjectAnimator ofFloat(View view,String property,float... frames) {
        if(!"translationX".equals(property))throw new IllegalArgumentException(property);
        ObjectAnimator anim=new ObjectAnimator();
        anim.setFloatValues(frames);
        anim.addUpdateListener(a->view.setTranslationX((Float)a.getAnimatedValue()));
        return anim;
    }
}
