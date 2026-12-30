package io.github.inigoml.mg4garage;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** A garage door seen from the front: the slats left in view tell how it is. */
final class DoorView extends View {
    private static final float WIDTH = 110, HEIGHT = 80;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Rules.DoorState status = Rules.DoorState.NO_DATA;

    DoorView(Context c) { super(c); }

    void show(Rules.DoorState newValue) {
        if (newValue == status) return;
        status = newValue;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float scale = Math.min(getWidth() / WIDTH, getHeight() / HEIGHT);
        float left = (getWidth() - WIDTH * scale) / 2, top = (getHeight() - HEIGHT * scale) / 2;

        boolean noData = status == Rules.DoorState.NO_DATA;
        // The frame is laid out in pixels: Android 9 draws scaled paths blurry.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3 * scale);
        paint.setColor(Ui.colors.frame);
        paint.setPathEffect(noData ? new DashPathEffect(new float[] {6 * scale, 5 * scale}, 0) : null);
        Path frame = new Path();
        frame.moveTo(5, 78);
        frame.lineTo(5, 14);
        frame.quadTo(5, 8, 11, 8);
        frame.lineTo(99, 8);
        frame.quadTo(105, 8, 105, 14);
        frame.lineTo(105, 78);
        Matrix toPixels = new Matrix();
        toPixels.setScale(scale, scale);
        toPixels.postTranslate(left, top);
        frame.transform(toPixels);
        c.drawPath(frame, paint);
        paint.setPathEffect(null);

        c.translate(left, top);
        c.scale(scale, scale);
        // Floor.
        paint.setStrokeWidth(3);
        c.drawLine(4, 78, 106, 78, paint);

        paint.setStyle(Paint.Style.FILL);
        if (noData) {
            paint.setColor(Ui.colors.muted);
            paint.setTextSize(34);
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText("?", 55, 56, paint);
            return;
        }
        int slats;
        switch (status) {
            case CLOSED: slats = 4; break;
            case OPEN: slats = 1; break;
            case CLOSING: slats = 3; break;
            default: slats = 2; break;
        }
        paint.setColor(status == Rules.DoorState.CLOSED ? Ui.colors.slatClosed : Ui.colors.slatMoving);
        for (int i = 0; i < slats; i++) c.drawRect(12, 15 + i * 16, 98, 28 + i * 16, paint);

        // Arrow under the slats while it moves.
        if (status == Rules.DoorState.OPENING) arrow(c, 66, -1);
        if (status == Rules.DoorState.CLOSING) arrow(c, 70, 1);
    }

    /** direction: -1 up, 1 down. */
    private void arrow(Canvas c, float y, int direction) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4);
        paint.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(45, y - 5 * direction, 55, y + 5 * direction, paint);
        c.drawLine(55, y + 5 * direction, 65, y - 5 * direction, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }
}
