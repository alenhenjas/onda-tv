package com.onda.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** cursore in stile ONDA: cerchio di vetro con bordo luminoso, si comprime al clic */
public class CursorView extends View {
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float r;
    private float press = 1f;

    public CursorView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        r = 13f * d;
        setLayerType(LAYER_TYPE_SOFTWARE, null); // serve per l'ombra sfumata (la view è piccola: costo nullo)
        shadow.setColor(Color.argb(110, 0, 0, 0));
        shadow.setMaskFilter(new BlurMaskFilter(6f * d, BlurMaskFilter.Blur.NORMAL));
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.2f * d);
        ring.setColor(Color.argb(245, 255, 255, 255));
        dot.setColor(Color.WHITE);
        int size = (int) (r * 2 + 16 * d);
        setMinimumWidth(size);
        setMinimumHeight(size);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        fill.setShader(new RadialGradient(w * 0.42f, h * 0.36f, r * 1.3f,
                new int[]{Color.argb(170, 190, 225, 255), Color.argb(110, 60, 130, 255), Color.argb(90, 30, 60, 200)},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onMeasure(int wm, int hm) {
        setMeasuredDimension(getSuggestedMinimumWidth(), getSuggestedMinimumHeight());
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, rr = r * press;
        c.drawCircle(cx, cy + 2, rr + 1, shadow);
        c.drawCircle(cx, cy, rr, fill);
        c.drawCircle(cx, cy, rr, ring);
        c.drawCircle(cx, cy, rr * 0.16f, dot);
    }

    /** centro del cursore = punta del clic */
    public float hotX() { return getTranslationX() + getWidth() / 2f; }
    public float hotY() { return getTranslationY() + getHeight() / 2f; }

    public void moveTo(float x, float y) {
        setTranslationX(x - getWidth() / 2f);
        setTranslationY(y - getHeight() / 2f);
    }

    public void pressAnim() {
        ValueAnimator a = ValueAnimator.ofFloat(1f, 0.72f, 1f);
        a.setDuration(220);
        a.addUpdateListener(v -> { press = (float) v.getAnimatedValue(); invalidate(); });
        a.start();
    }
}
