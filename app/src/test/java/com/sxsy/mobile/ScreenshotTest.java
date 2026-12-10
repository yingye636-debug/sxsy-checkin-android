package com.sxsy.mobile;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.LinearLayout;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/** 用原生图形后端渲染各页面，导出预览图 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenshotTest {

    private static final int W = 1233;
    private static final int H = 2673;

    @Before
    public void setUp() {
        Prefs.init(ApplicationProvider.getApplicationContext());
        AccountStore.init(ApplicationProvider.getApplicationContext());
        Logs.init(ApplicationProvider.getApplicationContext());
        AccountStore.saveAll(new java.util.ArrayList<>());
    }

    @Test
    public void captureAll() throws Exception {
        File dir = new File("build/reports/screenshots");
        if (!dir.exists()) dir.mkdirs();

        // 首页：空状态
        MainActivity main = Robolectric.buildActivity(MainActivity.class).setup().get();
        capture(main, new File(dir, "01_home_empty.png"));

        // 首页：多账号
        Account a1 = new Account();
        a1.name = "临渊";
        a1.cookie = "auth=abc";
        a1.money = "1286";
        a1.uid = "1024";
        a1.lastResult = "ok";
        a1.signDate = Prefs.today();
        a1.lastTime = Prefs.now();
        a1.lastMessage = "签到成功，获得 5 金钱 · 金钱 1286";
        AccountStore.upsert(a1);

        Account a2 = new Account();
        a2.name = "second_reader";
        a2.type = Account.TYPE_PASSWORD;
        a2.email = "reader@example.com";
        a2.password = "pw";
        a2.money = "530";
        a2.uid = "2048";
        a2.lastResult = "fail";
        a2.lastTime = Prefs.now();
        a2.lastMessage = "Cookie 已失效，请重新获取 Cookie 或改用邮箱密码登录";
        AccountStore.upsert(a2);

        Account a3 = new Account();
        a3.name = "夜读客";
        a3.cookie = "auth=xyz";
        a3.money = "88";
        a3.uid = "3072";
        AccountStore.upsert(a3);

        MainActivity main2 = Robolectric.buildActivity(MainActivity.class).setup().get();
        capture(main2, new File(dir, "02_home_accounts.png"));

        // 添加账号
        AddAccountActivity add = Robolectric.buildActivity(AddAccountActivity.class).setup().get();
        capture(add, new File(dir, "03_add_account.png"));
        add.findViewById(R.id.segPassword).performClick();
        capture(add, new File(dir, "04_add_password.png"));

        // 设置
        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        capture(settings, new File(dir, "05_settings.png"));

        // 日志
        Logs.write(Logs.LEVEL_OK, "临渊", "签到成功，获得 5 金钱 · 金钱 1286");
        Logs.write(Logs.LEVEL_ERR, "second_reader", "Cookie 已失效，请重新获取 Cookie");
        Logs.write(Logs.LEVEL_INFO, "系统", "签到结束，成功 1/2");
        LogsActivity logs = Robolectric.buildActivity(LogsActivity.class).setup().get();
        capture(logs, new File(dir, "06_logs.png"));

        // 账号操作弹窗（单独渲染面板布局，需使用带主题的 Activity 上下文）
        MainActivity host = Robolectric.buildActivity(MainActivity.class).setup().get();
        android.view.View sheet = android.view.LayoutInflater.from(host)
                .inflate(R.layout.sheet_account, null, false);
        ((android.widget.TextView) sheet.findViewById(R.id.tvTitle)).setText("临渊");
        ((android.widget.TextView) sheet.findViewById(R.id.tvSub)).setText("Cookie 登录 · 金钱 1286");
        captureView(sheet, new File(dir, "07_sheet.png"));
    }

    private void captureView(View root, File out) throws Exception {
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
        Bitmap bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        root.draw(canvas);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    private void capture(Activity activity, File out) throws Exception {
        View root = activity.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, W, H);
        Bitmap bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        root.draw(canvas);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }
}
