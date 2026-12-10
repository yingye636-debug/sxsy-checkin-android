package com.sxsy.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** 无头运行时冒烟测试：验证布局可加载、核心逻辑不崩溃 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class SmokeTest {

    @Before
    public void setUp() {
        Prefs.init(ApplicationProvider.getApplicationContext());
        AccountStore.init(ApplicationProvider.getApplicationContext());
        Logs.init(ApplicationProvider.getApplicationContext());
        AccountStore.saveAll(new ArrayList<>());
    }

    @Test
    public void mainActivityRendersEmptyState() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        TextView signed = activity.findViewById(R.id.tvSigned);
        assertNotNull(signed);
        assertEquals("0", signed.getText().toString());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.emptyView).getVisibility());
    }

    @Test
    public void mainActivityRendersAccounts() {
        Account a = new Account();
        a.name = "测试账号";
        a.cookie = "auth=abc; saltkey=def";
        a.money = "128";
        a.uid = "42";
        a.lastResult = "ok";
        a.signDate = Prefs.today();
        AccountStore.upsert(a);

        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        LinearLayout container = activity.findViewById(R.id.listContainer);
        assertEquals(1, container.getChildCount());
        assertEquals(View.GONE, activity.findViewById(R.id.emptyView).getVisibility());
        assertEquals("1", ((TextView) activity.findViewById(R.id.tvSigned)).getText().toString());

        TextView name = container.getChildAt(0).findViewById(R.id.tvName);
        assertEquals("测试账号", name.getText().toString());
    }

    @Test
    public void addAccountActivityLoads() {
        AddAccountActivity activity = Robolectric.buildActivity(AddAccountActivity.class).setup().get();
        assertNotNull(activity.findViewById(R.id.etCookie));
        assertEquals(View.VISIBLE, activity.findViewById(R.id.boxCookie).getVisibility());

        activity.findViewById(R.id.segPassword).performClick();
        assertEquals(View.VISIBLE, activity.findViewById(R.id.boxPassword).getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.boxCookie).getVisibility());
    }

    @Test
    public void settingsActivityLoads() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        assertNotNull(activity.findViewById(R.id.timeContainer));
        LinearLayout times = activity.findViewById(R.id.timeContainer);
        assertTrue(times.getChildCount() >= 1);
    }

    @Test
    public void logsActivityLoads() {
        Logs.write(Logs.LEVEL_OK, "测试账号", "签到成功 · 金钱 128");
        LogsActivity activity = Robolectric.buildActivity(LogsActivity.class).setup().get();
        LinearLayout container = activity.findViewById(R.id.container);
        assertTrue(container.getChildCount() >= 2); // 日期头 + 至少一条日志
    }

    @Test
    public void docsActivityLoads() {
        android.content.Intent intent = new android.content.Intent(
                ApplicationProvider.getApplicationContext(), DocsActivity.class);
        intent.putExtra("doc", "help");
        intent.putExtra("title", "使用说明");
        DocsActivity activity = Robolectric.buildActivity(DocsActivity.class, intent).setup().get();
        assertNotNull(activity.findViewById(R.id.web));
    }

    @Test
    public void accountJsonRoundTrip() throws Exception {
        Account a = new Account();
        a.name = "张三";
        a.type = Account.TYPE_PASSWORD;
        a.email = "a@b.com";
        a.password = "p@ss&word";
        a.ocrUrl = "https://ocr.example.com/ocr";
        a.money = "99";
        Account back = Account.fromJson(a.toJson());
        assertEquals(a.id, back.id);
        assertEquals("张三", back.name);
        assertEquals("a@b.com", back.email);
        assertEquals("p@ss&word", back.password);
        assertEquals("99", back.money);
        assertFalse(back.isCookieType());
    }

    @Test
    public void schedulerTimeMath() {
        assertTrue(Scheduler.delayUntil("09:10") > 0);
        assertTrue(Scheduler.delayUntil("09:10") <= 24L * 3600 * 1000);
        assertTrue(Scheduler.passedToday("00:00"));
        assertFalse(Scheduler.passedToday("23:59"));
    }

    @Test
    public void cookieParsing() {
        Http http = new Http("auth=abc; saltkey=def; ");
        assertEquals("auth=abc; saltkey=def", http.cookieHeader());
        assertTrue(http.hasCookie());
    }

    @Test
    public void timesSettingRoundTrip() {
        List<String> list = new ArrayList<>();
        list.add("08:00");
        list.add("20:30");
        Prefs.setTimes(list);
        assertEquals(list, Prefs.times());
    }

    @Test
    public void siteProbeNeverThrows() {
        Site.Probe p = Site.probe("sxsy33.com", "xx_auth=invalid");
        assertNotNull(p);
    }

    @Test
    public void webLoginActivityLoads() {
        WebLoginActivity activity = Robolectric.buildActivity(WebLoginActivity.class).setup().get();
        assertNotNull(activity.findViewById(R.id.web));
        assertNotNull(activity.findViewById(R.id.progress));
        assertEquals(View.VISIBLE, activity.findViewById(R.id.btnAction).getVisibility());

        android.webkit.WebView web = activity.findViewById(R.id.web);
        assertTrue(web.getSettings().getJavaScriptEnabled());
        assertTrue(web.getSettings().getDomStorageEnabled());
        assertFalse(web.getSettings().getAllowFileAccess());
    }

    @Test
    public void webLoginOnlyAllowsOfficialHosts() {
        String base = "sxsy33.com";
        assertTrue(WebLoginActivity.urlAllowed(
                "https://sxsy33.com/member.php?mod=logging&action=login", base));
        assertTrue(WebLoginActivity.urlAllowed("https://www.sxsy33.com/", base));
        assertTrue(WebLoginActivity.urlAllowed("https://sxsy.org/", base));
        assertTrue(WebLoginActivity.urlAllowed("about:blank", base));

        // 外部域名、子域伪装、明文协议一律拦截
        assertFalse(WebLoginActivity.urlAllowed("https://example.com/login", base));
        assertFalse(WebLoginActivity.urlAllowed("https://sxsy33.com.evil.com/", base));
        assertFalse(WebLoginActivity.urlAllowed("https://notsxsy33.com/", base));
        assertFalse(WebLoginActivity.urlAllowed("http://sxsy33.com/", base));
        assertFalse(WebLoginActivity.urlAllowed("intent://scan/#Intent;scheme=zxing;end", base));
    }

    @Test
    public void authCookieDetection() {
        assertNull(WebLoginActivity.authValue("xx_saltkey=abc; xx_visited=1"));
        assertNull(WebLoginActivity.authValue("xx_auth=deleted"));
        assertNull(WebLoginActivity.authValue(null));
        assertEquals("xx_auth=xyz", WebLoginActivity.authValue("xx_saltkey=abc; xx_auth=xyz"));
        assertEquals("auth=1", WebLoginActivity.authValue("auth=1"));
    }

    @Test
    public void alreadySignedDetection() {
        assertTrue(Site.isAlreadySigned("您今天已经签到过，请明天再来"));
        assertTrue(Site.isAlreadySigned("今日已签到"));
        assertTrue(Site.isAlreadySigned("请不要重复签到"));
        assertTrue(Site.isAlreadySigned("每天只能签到一次"));
        assertTrue(Site.isAlreadySigned("您今天已经领取过奖励"));
        assertTrue(Site.isAlreadySigned("已连续签到 3 天"));
        assertFalse(Site.isAlreadySigned("签到成功，获得 5 金钱"));
        assertFalse(Site.isAlreadySigned("您还未签到"));
        assertFalse(Site.isAlreadySigned("尚未签到"));
        assertFalse(Site.isAlreadySigned(""));
        assertFalse(Site.isAlreadySigned(null));
    }

    @Test
    public void pageSignedDetection() {
        // 页面里还留着签到入口：一律按"还没签"处理，宁可多发一次请求也不漏签
        assertFalse(Site.pageSaysSigned(
                "<a href=\"plugin.php?id=k_misign:sign&operation=qiandao\">签到</a> 今日已签到"));
        // 没有签到入口且页面写着已签到
        assertTrue(Site.pageSaysSigned("<div class=\"qds\">今日已签到</div>"));
        assertTrue(Site.pageSaysSigned("<p>您今天已经签到过了</p>"));
        assertFalse(Site.pageSaysSigned("<p>您还未签到</p>"));
        assertFalse(Site.pageSaysSigned(""));
        assertFalse(Site.pageSaysSigned(null));
    }

    @Test
    public void firstOpenCheckinIgnoresAutoSwitch() {
        // 补签开关开着、当天没触发过、有账号 → 必须触发（与「自动签到」定时开关无关）
        assertTrue(MainActivity.shouldCatchUp(true, "", "2026-12-10", 1));
        // 当天已经触发过 → 再次打开不重复
        assertFalse(MainActivity.shouldCatchUp(true, "2026-12-10", "2026-12-10", 1));
        // 开关关着 → 不触发
        assertFalse(MainActivity.shouldCatchUp(false, "", "2026-12-10", 1));
        // 没有启用中的账号 → 不触发
        assertFalse(MainActivity.shouldCatchUp(true, "", "2026-12-10", 0));
    }

    @Test
    public void htmlMessageIsCleaned() {
        String html = "<h3 class=\"flb\"><em>提示信息</em></h3>"
                + "<span><a href=\"javascript:;\" class=\"flbc\" onclick=\"closelayer()\">关闭</a></span>"
                + "<p>您今天已经签到过，请明天再来！</p>";
        String plain = Site.plain(html);
        assertFalse(plain.contains("<"));
        assertFalse(plain.contains("flb"));
        assertFalse(plain.contains("javascript"));
        assertTrue(plain.contains("您今天已经签到过"));

        // 失败消息同样不能把 HTML 带到界面上
        Runner.Result r = Runner.Result.fail(html);
        assertFalse(r.message.contains("<"));
        assertFalse(r.message.contains("flb"));

        assertEquals("a & b", Site.plain("<p>a &amp; b</p>"));
        assertEquals("", Site.plain(null));
    }

    @Test
    public void runnerHandlesNetworkFailureGracefully() {
        Account a = new Account();
        a.name = "离线账号";
        a.cookie = "auth=invalid";
        Runner.Result r = Runner.runOne(a, "sxsy21.com");
        assertNotNull(r);
        assertNotNull(r.message);
        assertFalse(r.message.isEmpty());
    }
}
