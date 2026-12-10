package com.sxsy.mobile;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;

import androidx.core.content.res.ResourcesCompat;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/** 渲染启动图标（方形、圆形、小尺寸、单色主题）供检查 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class IconPreviewTest {

    private static final int BRAND = 0xFFB33A2B;

    @Test
    public void renderIcons() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();
        File dir = new File("build/reports/screenshots");
        if (!dir.exists()) dir.mkdirs();

        int size = 432;
        Bitmap full = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(full);
        c.drawColor(BRAND);
        draw(ctx, R.drawable.ic_launcher_foreground, c, size, null);
        save(full, new File(dir, "icon_square.png"));

        // 圆形裁切（多数桌面启动器的实际形状）
        Bitmap round = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas rc = new Canvas(round);
        Path path = new Path();
        path.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW);
        rc.clipPath(path);
        rc.drawBitmap(full, 0, 0, null);
        save(round, new File(dir, "icon_round.png"));

        // 小尺寸（桌面图标约 48dp）
        Bitmap small = Bitmap.createScaledBitmap(full, 144, 144, true);
        save(small, new File(dir, "icon_small.png"));

        // 单色主题图标
        Bitmap mono = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas mc = new Canvas(mono);
        mc.drawColor(0xFF3A3A3A);
        draw(ctx, R.drawable.ic_launcher_monochrome, mc, size, 0xFFFFFFFF);
        save(mono, new File(dir, "icon_monochrome.png"));
    }

    private void draw(Context ctx, int resId, Canvas canvas, int size, Integer tint) {
        Drawable d = ResourcesCompat.getDrawable(ctx.getResources(), resId, null);
        if (d == null) throw new IllegalStateException("drawable not found: " + resId);
        d.setBounds(0, 0, size, size);
        if (tint != null) d.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN));
        d.draw(canvas);
    }

    private void save(Bitmap bmp, File out) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }
}
