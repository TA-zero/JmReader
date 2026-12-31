package com.jmreader.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** 线性图标（对应设计稿中的矢量图标）。 */
public class IconView extends View {
    public static final int LINK = 1;
    public static final int DOWNLOAD = 2;
    public static final int BOOK = 3;
    public static final int GEAR = 4;
    public static final int PAUSE = 5;
    public static final int PLAY = 6;
    public static final int TRASH = 7;
    public static final int FILE = 8;
    public static final int OPEN = 9;
    public static final int SLIDERS = 10;
    public static final int FOLDER = 11;
    public static final int LAYERS = 12;
    public static final int REFRESH = 13;
    public static final int WAKE = 14;
    public static final int BELL = 15;
    public static final int BAN = 16;
    public static final int PALETTE = 17;
    public static final int LOG = 18;
    public static final int INFO = 19;
    public static final int HEART = 20;
    public static final int BACK = 21;
    public static final int CHECK = 22;
    /** 三条杠（列表菜单）。 */
    public static final int MENU = 23;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private int icon = LINK;
    private int color = 0xFF14171A;
    private boolean filled = false;
    private float strokeDp = 2f;

    public IconView(Context c) {
        super(c);
        init();
    }

    public IconView(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    private void init() {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public IconView icon(int id) {
        this.icon = id;
        this.filled = id == PAUSE || id == PLAY;
        invalidate();
        return this;
    }

    public IconView color(int c) {
        this.color = c;
        invalidate();
        return this;
    }

    public IconView size(int dp) {
        setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                Theme.dpi(getContext(), dp), Theme.dpi(getContext(), dp)));
        return this;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int def = Theme.dpi(getContext(), 22);
        int w = resolveSize(def, widthSpec);
        int h = resolveSize(def, heightSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = getWidth() / 24f;
        canvas.save();
        canvas.scale(s, s);
        paint.setColor(color);
        paint.setStrokeWidth(strokeDp);
        paint.setStyle(filled ? Paint.Style.FILL : Paint.Style.STROKE);
        drawIcon(canvas);
        canvas.restore();
    }

    private void drawIcon(Canvas c) {
        path.reset();
        switch (icon) {
            case LINK: {
                c.save();
                c.rotate(-45, 12, 12);
                paint.setStyle(Paint.Style.STROKE);
                rect.set(1, 8.5f, 14, 15.5f);
                c.drawRoundRect(rect, 3.5f, 3.5f, paint);
                rect.set(10, 8.5f, 23, 15.5f);
                c.drawRoundRect(rect, 3.5f, 3.5f, paint);
                c.restore();
                break;
            }
            case DOWNLOAD: {
                path.moveTo(12, 3);
                path.lineTo(12, 15);
                path.moveTo(7, 10);
                path.lineTo(12, 15);
                path.lineTo(17, 10);
                path.moveTo(4, 16);
                path.lineTo(4, 20);
                path.lineTo(20, 20);
                path.lineTo(20, 16);
                c.drawPath(path, paint);
                break;
            }
            case BOOK: {
                path.moveTo(2.5f, 4);
                path.lineTo(7, 4);
                path.quadTo(11, 4, 11.5f, 8);
                path.lineTo(11.5f, 20);
                path.quadTo(8, 18, 2.5f, 17.5f);
                path.close();
                c.drawPath(path, paint);
                path.reset();
                path.moveTo(21.5f, 4);
                path.lineTo(17, 4);
                path.quadTo(13, 4, 12.5f, 8);
                path.lineTo(12.5f, 20);
                path.quadTo(16, 18, 21.5f, 17.5f);
                path.close();
                c.drawPath(path, paint);
                break;
            }
            case GEAR:
            case LAYERS: {
                if (icon == LAYERS) {
                    path.moveTo(12, 2);
                    path.lineTo(2, 7);
                    path.lineTo(12, 12);
                    path.lineTo(22, 7);
                    path.close();
                    c.drawPath(path, paint);
                    path.reset();
                    path.moveTo(2, 12);
                    path.lineTo(12, 17);
                    path.lineTo(22, 12);
                    c.drawPath(path, paint);
                    path.reset();
                    path.moveTo(2, 17);
                    path.lineTo(12, 22);
                    path.lineTo(22, 17);
                    c.drawPath(path, paint);
                    break;
                }
                c.drawCircle(12, 12, 8.2f, paint);
                c.drawCircle(12, 12, 3.2f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * 2 * i / 8.0;
                    float x1 = (float) (12 + Math.cos(a) * 8.2);
                    float y1 = (float) (12 + Math.sin(a) * 8.2);
                    float x2 = (float) (12 + Math.cos(a) * 10.4);
                    float y2 = (float) (12 + Math.sin(a) * 10.4);
                    c.drawLine(x1, y1, x2, y2, paint);
                }
                break;
            }
            case PAUSE: {
                rect.set(6, 5, 10, 19);
                c.drawRect(rect, paint);
                rect.set(14, 5, 18, 19);
                c.drawRect(rect, paint);
                break;
            }
            case PLAY: {
                path.moveTo(6, 5);
                path.lineTo(19, 12);
                path.lineTo(6, 19);
                path.close();
                c.drawPath(path, paint);
                break;
            }
            case TRASH: {
                path.moveTo(3, 6);
                path.lineTo(21, 6);
                path.moveTo(9, 6);
                path.lineTo(9, 4);
                path.lineTo(15, 4);
                path.lineTo(15, 6);
                path.moveTo(19, 6);
                path.lineTo(18, 20);
                path.lineTo(6, 20);
                path.lineTo(5, 6);
                path.moveTo(10, 11);
                path.lineTo(10, 16);
                path.moveTo(14, 11);
                path.lineTo(14, 16);
                c.drawPath(path, paint);
                break;
            }
            case FILE: {
                path.moveTo(14, 2);
                path.lineTo(7, 2);
                path.quadTo(5, 2, 5, 4);
                path.lineTo(5, 20);
                path.quadTo(5, 22, 7, 22);
                path.lineTo(17, 22);
                path.quadTo(19, 22, 19, 20);
                path.lineTo(19, 8);
                path.close();
                c.drawPath(path, paint);
                path.reset();
                path.moveTo(14, 2);
                path.lineTo(14, 8);
                path.lineTo(19, 8);
                c.drawPath(path, paint);
                break;
            }
            case OPEN: {
                path.moveTo(18, 13);
                path.lineTo(18, 19);
                path.quadTo(18, 21, 16, 21);
                path.lineTo(6, 21);
                path.quadTo(4, 21, 4, 19);
                path.lineTo(4, 8);
                path.quadTo(4, 6, 6, 6);
                path.lineTo(12, 6);
                path.moveTo(15, 3);
                path.lineTo(21, 3);
                path.lineTo(21, 9);
                path.moveTo(10, 14);
                path.lineTo(21, 3);
                c.drawPath(path, paint);
                break;
            }
            case SLIDERS: {
                path.moveTo(4, 21);
                path.lineTo(4, 14);
                path.moveTo(4, 10);
                path.lineTo(4, 3);
                path.moveTo(12, 21);
                path.lineTo(12, 12);
                path.moveTo(12, 8);
                path.lineTo(12, 3);
                path.moveTo(20, 21);
                path.lineTo(20, 16);
                path.moveTo(20, 12);
                path.lineTo(20, 3);
                path.moveTo(1, 14);
                path.lineTo(7, 14);
                path.moveTo(9, 8);
                path.lineTo(15, 8);
                path.moveTo(17, 16);
                path.lineTo(23, 16);
                c.drawPath(path, paint);
                break;
            }
            case FOLDER: {
                path.moveTo(22, 19);
                path.quadTo(22, 21, 20, 21);
                path.lineTo(4, 21);
                path.quadTo(2, 21, 2, 19);
                path.lineTo(2, 5);
                path.quadTo(2, 3, 4, 3);
                path.lineTo(9, 3);
                path.lineTo(11, 6);
                path.lineTo(20, 6);
                path.quadTo(22, 6, 22, 8);
                path.close();
                c.drawPath(path, paint);
                break;
            }
            case REFRESH: {
                rect.set(3, 3, 21, 21);
                path.addArc(rect, -50, 285);
                c.drawPath(path, paint);
                path.reset();
                path.moveTo(23, 4);
                path.lineTo(23, 10);
                path.lineTo(17, 10);
                c.drawPath(path, paint);
                break;
            }
            case WAKE: {
                path.moveTo(5, 12);
                path.lineTo(5, 7);
                path.quadTo(5, 5, 7, 5);
                path.lineTo(17, 5);
                path.quadTo(19, 5, 19, 7);
                path.lineTo(19, 12);
                path.moveTo(12, 2);
                path.lineTo(12, 12);
                path.moveTo(8, 21);
                path.lineTo(16, 21);
                c.drawPath(path, paint);
                break;
            }
            case BELL: {
                path.moveTo(18, 8);
                path.quadTo(18, 2, 12, 2);
                path.quadTo(6, 2, 6, 8);
                path.quadTo(6, 17, 3, 17);
                path.lineTo(21, 17);
                path.quadTo(18, 17, 18, 8);
                c.drawPath(path, paint);
                path.reset();
                path.moveTo(13.7f, 21);
                path.quadTo(12, 23, 10.3f, 21);
                c.drawPath(path, paint);
                break;
            }
            case BAN: {
                c.drawCircle(12, 12, 9.5f, paint);
                c.drawLine(5.3f, 5.3f, 18.7f, 18.7f, paint);
                break;
            }
            case PALETTE: {
                c.drawCircle(12, 12, 9.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(13.5f, 7, 1.1f, paint);
                c.drawCircle(17.5f, 11, 1.1f, paint);
                c.drawCircle(8.5f, 8, 1.1f, paint);
                c.drawCircle(7.5f, 13, 1.1f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            }
            case LOG: {
                rect.set(4, 3, 20, 21);
                c.drawRoundRect(rect, 2, 2, paint);
                c.drawLine(8, 8, 16, 8, paint);
                c.drawLine(8, 12, 16, 12, paint);
                c.drawLine(8, 16, 13, 16, paint);
                break;
            }
            case INFO: {
                c.drawCircle(12, 12, 9.5f, paint);
                c.drawLine(12, 16, 12, 11.5f, paint);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 8, 1.1f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            }
            case HEART: {
                path.moveTo(12, 20.5f);
                path.cubicTo(6, 16, 3, 13, 3, 9);
                path.cubicTo(3, 5.5f, 6.5f, 3.5f, 9.5f, 5.5f);
                path.lineTo(12, 7.5f);
                path.lineTo(14.5f, 5.5f);
                path.cubicTo(17.5f, 3.5f, 21, 5.5f, 21, 9);
                path.cubicTo(21, 13, 18, 16, 12, 20.5f);
                c.drawPath(path, paint);
                break;
            }
            case BACK: {
                path.moveTo(15, 5);
                path.lineTo(8, 12);
                path.lineTo(15, 19);
                c.drawPath(path, paint);
                break;
            }
            case CHECK: {
                path.moveTo(20, 6);
                path.lineTo(9, 17);
                path.lineTo(4, 12);
                c.drawPath(path, paint);
                break;
            }
            case MENU: {
                path.moveTo(4, 6.5f);
                path.lineTo(20, 6.5f);
                path.moveTo(4, 12);
                path.lineTo(20, 12);
                path.moveTo(4, 17.5f);
                path.lineTo(20, 17.5f);
                c.drawPath(path, paint);
                break;
            }
            default:
                break;
        }
    }
}
