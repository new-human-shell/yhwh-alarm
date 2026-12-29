package com.thedynamiclinker.yhwh.tenistime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** A little valley at dawn. Draw at the view's actual resolution, including split screen. */
final class Horizon extends View {
    private final boolean blue;
    private final boolean centered;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trail = new Path();

    Horizon(Context context, boolean blue, boolean centered) {
        super(context);
        this.blue = blue;
        this.centered = centered;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private void fade(float top, float bottom, int... colors) {
        brush.setShader(new LinearGradient(0, top, 0, bottom, colors, null, Shader.TileMode.CLAMP));
    }

    private void ink(int color) {
        brush.setShader(null);
        brush.setColor(color);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float x = w * (centered ? .50f : .80f);
        float y = h * .55f;
        float r = Math.min(w * (centered ? .12f : .088f), h * .20f);
        if (blue) fade(0, h, 0xff172445, 0xff34578B, 0xff88cae0, 0xff445176);
        else fade(0, h, 0xff201e45, 0xff5d4777, 0xffd77e87, 0xffffb275, 0xff9a6078);
        c.drawRect(0, 0, w, h, brush);
        brush.setShader(new RadialGradient(x, y, r * 3.45f, blue ? 0xffa5eaff : 0xffffb475,
                blue ? 0x0098ceff : 0x00ff995c, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, brush);
        for (int i = 0; i < 41; i++) {
            float sx = w * ((i * 197 + 71) % 419) / 419;
            float sy = h * (.045f + ((i * 73 + 8) % 131) / 320f);
            if (Math.hypot(sx-x, sy-y) < r * 1.6) continue;
            ink(Color.argb(110 + i * 13 % 120, 255, 249, 225));
            float a = Math.max(1, r * (.012f + (i % 4) * .006f));
            c.drawCircle(sx, sy, a, brush);
            if (i % 6 == 1) {
                c.drawOval(sx - a * 3, sy - a * .5f, sx + a * 3, sy + a * .5f, brush);
                c.drawOval(sx - a * .5f, sy - a * 4, sx + a * .5f, sy + a * 4, brush);
            }
        }
        ink(0x20fff4df);
        c.drawCircle(x, y, r * 1.28f, brush);
        c.drawCircle(x, y, r * 1.53f, brush);
        fade(y-r, y+r, 0xfffff9d9, blue ? 0xffd6fcff : 0xffffce82);
        c.drawCircle(x, y, r, brush);
        // Layers run off both edges. The valley sits under the sun.
        c.save();
        c.translate(x, 0);
        c.scale(w, h);
        ridge(c, blue ? 0xff527399 : 0xffa05e80,
                -1,.43f, -.58f,.54f, -.50f,.45f, -.40f,.55f, -.31f,.49f, -.23f,.56f, -.18f,.52f,
                -.07f,.65f, -.02f,.62f, .03f,.68f, .11f,.58f, .16f,.61f, .32f,.40f, .58f,.56f, 1,.26f);
        ridge(c, blue ? 0xff324d75 : 0xff603f69,
                -1,.64f, -.64f,.55f, -.44f,.73f, -.34f,.65f, -.26f,.69f, -.22f,.64f, -.13f,.75f,
                -.08f,.71f, .01f,.79f, .13f,.65f, .22f,.69f, .37f,.58f, .6f,.76f, 1,.7f);
        ridge(c, blue ? 0xff253257 : 0xff393052,
                -1,.8f, -.48f,.7f, -.33f,.83f, -.23f,.77f, -.12f,.80f, -.07f,.85f, .08f,.77f,
                .15f,.73f, .23f,.67f, .4f,.82f, .6f,.63f, 1,.95f);
        ridge(c, 0xff191d37, -1,.8f, -.57f,.85f, -.33f,.91f, -.27f,.85f, -.10f,.91f,
                .04f,.89f, .18f,.78f, .28f,.74f, .40f,.81f, .54f,.69f, 1,.94f);
        c.restore();
        for (int i = 0; i < 30; i++) {
            float sx = x + (.06f + .018f*i) * w;
            float ground = h * Math.max(.81f, .94f - i * .012f);
            pine(c, sx, ground, h * (.07f + (i * 17 % 12) * .012f));
            if (centered) pine(c, w-sx, h*.94f, h * (.08f + (i * 19 % 7) * .019f));
        }
        if (!centered) {
            brush.setShader(new LinearGradient(0,0,w*.89f,0,new int[]{0xf3181d37,0xcf211f41,0},
                    new float[]{0,.46f,1}, Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,brush);
        } else {
            fade(h*.76f,h,0x00101322,0xff101322);
            c.drawRect(0,h*.76f,w,h,brush);
        }
    }

    private void ridge(Canvas c, int color, float... outline) {
        ink(color);
        trail.rewind();
        trail.moveTo(-1, 1);
        for (int i = 0; i < outline.length; i += 2) trail.lineTo(outline[i], outline[i+1]);
        trail.lineTo(1, 1);
        trail.close();
        c.drawPath(trail, brush);
    }

    private void pine(Canvas c, float x, float y, float size) {
        ink(0xff191d37);
        for (int i=0; i<3; i++) {
            float top = y-size+i*size*.23f;
            float width = size*(.10f+i*.035f);
            trail.rewind();
            trail.moveTo(x, top);
            trail.lineTo(x+width, top+size*.54f);
            trail.lineTo(x-width, top+size*.54f);
            trail.close();
            c.drawPath(trail, brush);
        }
    }
}
