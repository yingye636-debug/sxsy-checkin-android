package com.sxsy.mobile;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 尚香书苑（Discuz）签到逻辑。
 * 签到插件标识会随站点改版变化（历史上出现过 k_misign:sign、sx_signin:index），
 * 因此这里不写死插件名：先从站点首页发现「签到」入口，再从签到页里解析真正的签到动作。
 */
public class Site {

    private static final Pattern HOST_PATTERN = Pattern.compile("href=\"https://([^/\"]+)");
    private static final Pattern FORM_HASH = Pattern.compile("name=\"formhash\" value=\"([a-zA-Z0-9]{8})\"");
    private static final Pattern SEC_CODE_HASH = Pattern.compile("seccode_([a-zA-Z0-9]{6})");
    private static final Pattern LOGIN_HASH = Pattern.compile("main_messaqge_([a-zA-Z0-9]{5})");
    private static final Pattern CDATA = Pattern.compile("<!\\[CDATA\\[(.*?)\\]\\]>", Pattern.DOTALL);
    private static final Pattern SIGN_FORM_HASH = Pattern.compile("formhash=([a-zA-Z0-9]{8})");
    private static final Pattern MONEY = Pattern.compile("金钱:\\s*</em>(\\d+)");
    private static final Pattern MONEY_ALT = Pattern.compile("金钱[：:]?\\s*</em>\\s*(?:<[^>]+>)*\\s*(\\d+)");
    private static final Pattern UID = Pattern.compile("uid=(\\d+)");
    private static final Pattern USERNAME_TITLE = Pattern.compile("<title>\\s*([^<>]{1,24}?)\\s*的个人空间");
    private static final Pattern USERNAME_MT = Pattern.compile("class=\"[^\"]*\\bmt\\b[^\"]*\"[^>]*>\\s*([^<>]{1,24}?)\\s*<");

    /** 兜底的签到插件清单（首页发现失败时按顺序尝试） */
    private static final String[] FALLBACK_PLUGINS = {"k_misign:sign", "sx_signin:index"};

    /** 链接 / 表单里出现这些词的一律不碰，避免误触充值、退出之类的动作 */
    private static final String[] DANGEROUS = {
            "logout", "login", "退出", "注销", "取消", "删除", "购买", "充值", "兑换",
            "抽奖", "举报", "收藏", "退出登录", "delete", "buy", "pay"
    };

    public static class SignResult {
        public boolean ok;
        /** 今日已经签到过（按成功处理，参考 wb-checkin-android 的 already 语义） */
        public boolean already;
        public String message = "";
        /** 站点原始返回 / 诊断信息（已转纯文本、截断），仅用于日志排查 */
        public String raw = "";
        public boolean needLogin;
    }

    public static class Info {
        public String money = "";
        public String uid = "";
    }

    public static class LoginResult {
        public boolean ok;
        public String message = "";
    }

    /** 一个候选的签到动作 */
    static class SignEntry {
        String url = "";
        String body = "";      // 非空表示 POST
        String label = "";     // 触发它的文字，仅用于日志
        int score = 0;

        String method() {
            return body.isEmpty() ? "GET" : "POST";
        }
    }

    /** 从发布页解析最新域名，失败则回落到缓存/默认域名。force 为 false 时 6 小时内不重复请求。 */
    public static String resolveHost(boolean force) {
        String cached = Prefs.host();
        if (!Prefs.autoHost()) return cached;
        if (!force && System.currentTimeMillis() - Prefs.hostTime() < 6L * 3600 * 1000) {
            return cached;
        }
        try {
            Http http = new Http();
            Http.Resp resp = http.get(Prefs.PUBLISH_URL);
            if (resp.ok()) {
                Matcher m = HOST_PATTERN.matcher(resp.text);
                if (m.find()) {
                    String host = m.group(1).trim();
                    if (!host.isEmpty()) {
                        Prefs.setHost(host);
                        return host;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return cached;
    }

    /** Cookie 是否仍然有效 */
    public static boolean checkCookie(String host, Http http) {
        try {
            Http.Resp resp = http.get("https://" + host + "/home.php?mod=space");
            if (!resp.ok()) return false;
            return !notLoggedIn(resp.text);
        } catch (Exception e) {
            return false;
        }
    }

    /** 页面是否处于未登录（游客）状态 */
    private static boolean notLoggedIn(String html) {
        if (html == null) return true;
        return html.contains("请先登录") || html.contains("您需要登录") || html.contains("立即登录");
    }

    /** 页面是否在说"插件不存在或已关闭" */
    static boolean pluginMissing(String html) {
        if (html == null || html.isEmpty()) return false;
        String t = plain(html).replaceAll("\\s+", "");
        return t.contains("插件不存在") || t.contains("插件已关闭") || t.contains("插件已停用")
                || t.contains("没有找到插件") || t.contains("指定的插件不存在");
    }

    /** 网页登录后用 Cookie 校验登录态，并读取 uid / 用户名 / 金钱 */
    public static class Probe {
        public boolean logged;
        public String uid = "";
        public String username = "";
        public String money = "";
    }

    public static Probe probe(String host, String cookieHeader) {
        Probe p = new Probe();
        try {
            Http http = new Http(cookieHeader);
            Http.Resp space = http.get("https://" + host + "/home.php?mod=space");
            if (!space.ok() || notLoggedIn(space.text)) return p;
            p.logged = true;

            Matcher n = USERNAME_TITLE.matcher(space.text);
            if (!n.find()) {
                n = USERNAME_MT.matcher(space.text);
                if (!n.find()) n = null;
            }
            if (n != null) p.username = n.group(1).trim();

            Http.Resp credit = http.get("https://" + host + "/home.php?mod=spacecp&ac=credit&showcredit=1");
            if (credit.ok()) {
                Matcher m = MONEY.matcher(credit.text);
                if (!m.find()) {
                    m = MONEY_ALT.matcher(credit.text);
                    if (!m.find()) m = null;
                }
                if (m != null) p.money = m.group(1);
                Matcher u = UID.matcher(credit.text);
                if (u.find()) p.uid = u.group(1);
            }
            if (p.uid.isEmpty()) {
                Matcher u2 = UID.matcher(space.text);
                if (u2.find()) p.uid = u2.group(1);
            }
        } catch (Exception ignored) {
        }
        return p;
    }

    /** 明确表示"今天已经签过"的措辞 */
    private static final String[] ALREADY_KEYS = {
            "已签到", "已经签到", "签到过", "明天再来", "明日再来", "重复签到",
            "重复领取", "每天只能", "每日只能", "今日已签", "本日已签",
            "已连续签到", "连续签到", "已领取", "已经领取", "不能重复", "已参与"
    };

    /** 出现这些说明其实还没签，不能判为已签 */
    private static final String[] NOT_ALREADY_KEYS = {
            "未签到", "尚未签到", "没有签到", "还未签到", "未签"
    };

    /** 是否为"今日已签到"提示（明确写着签到成功的不算） */
    static boolean isAlreadySigned(String text) {
        if (text == null) return false;
        String t = text.replaceAll("\\s+", "");
        if (t.isEmpty()) return false;
        if (t.contains("签到成功")) return false;
        for (String k : NOT_ALREADY_KEYS) {
            if (t.contains(k)) return false;
        }
        for (String k : ALREADY_KEYS) {
            if (t.contains(k)) return true;
        }
        return false;
    }

    /**
     * 签到页是否已经显示"今日已签到"。
     * 页面里如果还留着签到入口（operation=qiandao），一律按"还没签"处理，宁可多发一次请求也不漏签。
     */
    static boolean pageSaysSigned(String html) {
        if (html == null || html.isEmpty()) return false;
        String lower = html.toLowerCase(Locale.ROOT);
        // 页面里还留着签到入口：一律按"还没签"处理，宁可多发一次请求也不漏签
        if (lower.contains("operation=qiandao") || lower.contains("operation=sign")
                || lower.contains("operation=checkin") || lower.contains("action=sign")) {
            return false;
        }
        return isAlreadySigned(plain(html));
    }

    /** HTML 片段转可读纯文本：去脚本/样式/标签、解码实体、压缩空白 */
    static String plain(String html) {
        if (html == null) return "";
        String s = html;
        s = s.replaceAll("(?is)<script[^>]*>.*?</script>", " ");
        s = s.replaceAll("(?is)<style[^>]*>.*?</style>", " ");
        s = s.replaceAll("(?s)<!--.*?-->", " ");
        s = s.replaceAll("(?i)<br\\s*/?>", "\n");
        s = s.replaceAll("(?i)</(p|div|h[1-6]|li|tr|td)>", "\n");
        s = s.replaceAll("<[^>]+>", " ");
        s = decodeEntities(s);
        s = s.replaceAll("[ \\t\\x0B\\f\\r]+", " ");
        s = s.replaceAll("\\s*\\n\\s*", "\n");
        s = s.replaceAll("\\n{2,}", "\n");
        return s.trim();
    }

    private static String decodeEntities(String s) {
        s = s.replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]{1,6});").matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String replacement = m.group();
            try {
                int code = m.group(1).isEmpty()
                        ? Integer.parseInt(m.group(2))
                        : Integer.parseInt(m.group(2), 16);
                if (code > 0 && code <= 0xFFFF) replacement = String.valueOf((char) code);
            } catch (Exception ignored) {
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static SignResult alreadyResult() {
        SignResult r = new SignResult();
        r.ok = true;
        r.already = true;
        r.message = "今日已签到";
        return r;
    }

    // ===================== 签到入口发现 =====================

    private static final Pattern PLUGIN_LINK = Pattern.compile(
            "(?is)href\\s*=\\s*[\"']([^\"']*plugin\\.php\\?id=[^\"']+)[\"'][^>]*>(.*?)</a>");
    private static final Pattern PLUGIN_ID = Pattern.compile("id=([a-zA-Z0-9_]+:[a-zA-Z0-9_]+)");

    /** 从站点首页里找出文字含"签到"的插件入口，返回插件标识（如 sx_signin:index） */
    static String discoverSignPlugin(String host, Http http) {
        for (String path : new String[]{"forum.php", "index.php", ""}) {
            try {
                Http.Resp resp = http.get("https://" + host + "/" + path);
                if (!resp.ok()) continue;
                Matcher m = PLUGIN_LINK.matcher(resp.text);
                while (m.find()) {
                    String href = decodeEntities(m.group(1));
                    String text = plain(m.group(2));
                    if (!text.contains("签到")) continue;
                    Matcher id = PLUGIN_ID.matcher(href);
                    if (id.find()) return id.group(1);
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static final Pattern A_TAG = Pattern.compile("(?is)<a\\b([^>]*)>(.*?)</a>");
    private static final Pattern FORM_BLOCK = Pattern.compile("(?is)<form\\b([^>]*)>(.*?)</form>");
    private static final Pattern INPUT_TAG = Pattern.compile("(?is)<input\\b([^>]*)>");
    private static final Pattern BUTTON_TAG = Pattern.compile("(?is)<button\\b([^>]*)>(.*?)</button>");
    private static final Pattern ATTR_HREF = Pattern.compile("(?is)\\bhref\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern ATTR_ONCLICK = Pattern.compile("(?is)\\bonclick\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern ATTR_ACTION = Pattern.compile("(?is)\\baction\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern ATTR_METHOD = Pattern.compile("(?is)\\bmethod\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern ATTR_NAME = Pattern.compile("(?is)\\bname\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern ATTR_VALUE = Pattern.compile("(?is)\\bvalue\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern ATTR_TYPE = Pattern.compile("(?is)\\btype\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern JS_URL = Pattern.compile("(?i)['\"]([^'\"]*plugin\\.php[^'\"]*)['\"]");
    private static final Pattern OPERATION = Pattern.compile("(?i)operation=([a-z0-9_]+)");

    /** 把页面里出现的 %3A 之类还原，并统一成小写，便于匹配插件标识 */
    private static String norm(String s) {
        return decodeEntities(s).replace("%3a", ":").replace("%3A", ":").toLowerCase(Locale.ROOT);
    }

    /** 相对地址转绝对地址；非本站地址一律丢弃 */
    private static String abs(String host, String href) {
        try {
            String h = decodeEntities(href).trim();
            if (h.isEmpty() || h.toLowerCase(Locale.ROOT).startsWith("javascript:")) return null;
            java.net.URL u = new java.net.URL(new java.net.URL("https://" + host + "/plugin.php?id=x"), h);
            if (!u.getHost().equalsIgnoreCase(host)) return null;
            return u.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static String attr(Pattern p, String attrs) {
        Matcher m = p.matcher(attrs);
        return m.find() ? m.group(1) : null;
    }

    /** 这个地址 / 文字看起来是不是"签到"动作 */
    static boolean looksLikeSign(String url, String text, String pluginId) {
        String u = norm(url);
        if (!u.contains("plugin.php")) return false;
        if (!u.contains("id=" + pluginId.toLowerCase(Locale.ROOT))) return false;
        String t = text == null ? "" : text.replaceAll("\\s+", "");
        for (String bad : DANGEROUS) {
            if (u.contains(bad) || t.contains(bad)) return false;
        }
        if (t.contains("签到")) return true;
        Matcher op = OPERATION.matcher(u);
        if (op.find()) {
            String v = op.group(1);
            return v.contains("sign") || v.contains("qiandao") || v.contains("checkin");
        }
        return false;
    }

    /** 从签到页里解析出所有候选的签到动作 */
    static List<SignEntry> extractEntries(String html, String host, String pluginId) {
        List<SignEntry> out = new ArrayList<>();
        if (html == null || html.isEmpty()) return out;
        Set<String> seen = new LinkedHashSet<>();
        String pageFormhash = null;
        Matcher fh = SIGN_FORM_HASH.matcher(html);
        if (fh.find()) pageFormhash = fh.group(1);

        // 1) 链接
        Matcher am = A_TAG.matcher(html);
        while (am.find()) {
            String attrs = am.group(1);
            String text = plain(am.group(2));
            String href = attr(ATTR_HREF, attrs);
            String onclick = attr(ATTR_ONCLICK, attrs);
            String raw = href;
            if (raw == null && onclick != null) {
                Matcher jm = JS_URL.matcher(onclick);
                raw = jm.find() ? jm.group(1) : null;
            }
            if (raw == null) continue;
            String url = abs(host, raw);
            if (url == null) continue;
            if (!looksLikeSign(url, text, pluginId)) continue;
            if (!seen.add(url)) continue;
            SignEntry e = new SignEntry();
            e.url = url;
            e.label = text;
            e.score = score(url, text);
            out.add(e);
        }

        // 2) 表单
        Matcher fm = FORM_BLOCK.matcher(html);
        while (fm.find()) {
            String attrs = fm.group(1);
            String inner = fm.group(2);
            String action = attr(ATTR_ACTION, attrs);
            if (action == null) continue;
            String base = abs(host, action);
            if (base == null) continue;

            String method = attr(ATTR_METHOD, attrs);
            boolean isPost = method != null && method.equalsIgnoreCase("post");

            StringBuilder body = new StringBuilder();
            StringBuilder query = new StringBuilder();
            collectFields(inner, isPost ? body : query);
            String fields = isPost ? body.toString() : query.toString();

            // 表单本身可能没有可见文字（按钮文字在 value 里），所以把字段也纳入判断
            String checkUrl = fields.isEmpty() ? base
                    : base + (base.contains("?") ? "&" : "?") + fields;
            String formText = plain(inner) + " " + plain(fields);
            if (!looksLikeSign(checkUrl, formText, pluginId)) continue;

            String url = base;
            if (!isPost && !fields.isEmpty()) {
                url = base + (base.contains("?") ? "&" : "?") + fields;
            }
            if (!seen.add(url + "|" + body)) continue;
            SignEntry e = new SignEntry();
            e.url = url;
            e.body = isPost ? fields : "";
            e.label = formText;
            e.score = score(checkUrl, formText) + 1;
            out.add(e);
        }

        // 3) 兜底：脚本里出现带 operation= 的同插件地址
        // 前缀不能是域名或路径的一部分，否则会把外部站点里的同名相对路径误当本站地址
        Matcher sm = Pattern.compile("(?i)(?<![a-zA-Z0-9./_\\-])(plugin\\.php\\?id=" + Pattern.quote(pluginId)
                + "[^\"'\\s<>]*operation=[a-z0-9_]+[^\"'\\s<>]*)").matcher(normKeepCase(html));
        while (sm.find()) {
            String url = abs(host, sm.group(1));
            if (url == null) continue;
            if (!looksLikeSign(url, "", pluginId)) continue;
            if (!seen.add(url)) continue;
            SignEntry e = new SignEntry();
            e.url = url;
            e.label = "(脚本内地址)";
            e.score = score(url, "");
            out.add(e);
        }

        // formhash 缺失时补上（部分插件靠页面里的 formhash 校验）
        if (pageFormhash != null) {
            for (SignEntry e : out) {
                if (!e.url.toLowerCase(Locale.ROOT).contains("formhash=")
                        && !e.body.contains("formhash=")) {
                    if (e.body.isEmpty()) {
                        e.url = e.url + (e.url.contains("?") ? "&" : "?") + "formhash=" + pageFormhash;
                    } else {
                        e.body = e.body + "&formhash=" + pageFormhash;
                    }
                }
            }
        }

        out.sort((a, b) -> Integer.compare(b.score, a.score));
        return out;
    }

    private static String normKeepCase(String s) {
        return decodeEntities(s).replace("%3a", ":").replace("%3A", ":");
    }

    private static void collectFields(String inner, StringBuilder out) {
        Matcher im = INPUT_TAG.matcher(inner);
        while (im.find()) {
            String attrs = im.group(1);
            String name = attr(ATTR_NAME, attrs);
            if (name == null) continue;
            String type = attr(ATTR_TYPE, attrs);
            if (type != null) {
                String ty = type.toLowerCase(Locale.ROOT);
                // 只收隐藏域与提交按钮；单选/文本框不是必填，忽略以免误填
                if (!ty.equals("hidden") && !ty.equals("submit")) continue;
            }
            String value = attr(ATTR_VALUE, attrs);
            if (value == null) value = "";
            appendField(out, name, decodeEntities(value));
        }
        Matcher bm = BUTTON_TAG.matcher(inner);
        while (bm.find()) {
            String name = attr(ATTR_NAME, bm.group(1));
            if (name == null) continue;
            String value = attr(ATTR_VALUE, bm.group(1));
            appendField(out, name, value == null ? "" : decodeEntities(value));
        }
    }

    private static void appendField(StringBuilder out, String name, String value) {
        if (out.length() > 0) out.append('&');
        out.append(enc(name)).append('=').append(enc(value));
    }

    private static int score(String url, String text) {
        int s = 0;
        String u = norm(url);
        String t = text == null ? "" : text.replaceAll("\\s+", "");
        if (u.contains("formhash=")) s += 4;
        if (u.contains("operation=")) s += 3;
        if (u.contains("qiandao") || u.contains("operation=sign")) s += 3;
        if (t.contains("签到")) s += 2;
        if (t.contains("立即") || t.contains("马上")) s += 1;
        return s;
    }

    // ===================== 签到主流程 =====================

    /** 签到：自动发现签到插件与签到动作 */
    public static SignResult sign(String host, Http http) {
        SignResult r = new SignResult();
        StringBuilder tried = new StringBuilder();

        List<String> plugins = new ArrayList<>();
        String found = discoverSignPlugin(host, http);
        if (found != null && !found.isEmpty()) plugins.add(found);
        for (String p : FALLBACK_PLUGINS) {
            if (!plugins.contains(p)) plugins.add(p);
        }

        for (String plugin : plugins) {
            SignResult one = signWithPlugin(host, http, plugin, tried);
            if (one == null) continue;
            if (one.ok || one.already || one.needLogin) return one;
            if (r.raw.isEmpty() && !one.raw.isEmpty()) r.raw = one.raw;
        }

        r.ok = false;
        r.raw = tried.length() > 0 ? "已尝试：" + tried.toString().trim() : r.raw;
        r.message = "签到失败：站点签到插件可能已更换或已关闭";
        return r;
    }

    /** 用指定插件尝试签到；插件不可用时返回 null 继续换下一个 */
    private static SignResult signWithPlugin(String host, Http http, String plugin, StringBuilder tried) {
        String pageUrl = "https://" + host + "/plugin.php?id=" + plugin;
        Http.Resp page;
        try {
            page = http.get(pageUrl);
        } catch (Exception e) {
            tried.append(plugin).append("(请求失败) ");
            return null;
        }
        if (!page.ok()) {
            tried.append(plugin).append("(HTTP ").append(page.code).append(") ");
            return null;
        }
        if (notLoggedIn(page.text)) {
            SignResult r = new SignResult();
            r.needLogin = true;
            r.message = "Cookie 已失效，需要重新登录";
            return r;
        }
        if (pluginMissing(page.text)) {
            tried.append(plugin).append("(插件不存在) ");
            return null;
        }
        if (pageSaysSigned(page.text)) return alreadyResult();

        List<SignEntry> entries = extractEntries(page.text, host, plugin);

        // 老插件兜底：页面没有可点入口时，按上游脚本的固定地址拼一次
        if (entries.isEmpty() && "k_misign:sign".equals(plugin)) {
            Matcher m = SIGN_FORM_HASH.matcher(page.text);
            if (m.find()) {
                SignEntry e = new SignEntry();
                e.url = "https://" + host + "/plugin.php?id=k_misign:sign&operation=qiandao"
                        + "&format=global_usernav_extra&formhash=" + m.group(1)
                        + "&inajax=1&ajaxtarget=k_misign_topb";
                e.label = "(固定地址)";
                e.score = 1;
                entries.add(e);
            }
        }

        if (entries.isEmpty()) {
            tried.append(plugin).append("(未找到签到入口) ");
            return null;
        }

        SignResult last = null;
        int limit = Math.min(entries.size(), 4);
        for (int i = 0; i < limit; i++) {
            SignEntry e = entries.get(i);
            SignResult one = submit(host, http, e, plugin);
            if (one.ok || one.already || one.needLogin) return one;
            tried.append(plugin).append("→").append(shortLabel(e)).append(" ");
            if (last == null) last = one;
        }
        return last;
    }

    private static String shortLabel(SignEntry e) {
        String s = e.url;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(q + 1);
        if (s.length() > 60) s = s.substring(0, 60) + "…";
        return e.method() + " " + s;
    }

    private static SignResult submit(String host, Http http, SignEntry e, String plugin) {
        SignResult r = new SignResult();
        try {
            Http.Resp resp = e.body.isEmpty() ? http.get(e.url) : http.postForm(e.url, e.body);
            String text = cdata(resp.text);
            String source = text != null ? text : resp.text;
            String message = plain(source);
            r.raw = snippet(source);

            if (notLoggedIn(resp.text)) {
                r.needLogin = true;
                r.message = "Cookie 已失效，需要重新登录";
                return r;
            }
            if (pluginMissing(resp.text)) {
                r.ok = false;
                r.message = "签到插件不存在或已关闭";
                return r;
            }
            if (isAlreadySigned(message)) return alreadyResult();
            r.message = message;
            r.ok = isSignSuccess(message);
            if (!r.ok) {
                if (message.isEmpty()) r.message = "签到响应异常（HTTP " + resp.code + "）";
                // 站点措辞没认出来时，回到签到页再确认一次，避免把"已签过"显示成失败
                if (confirmSigned(host, http, plugin)) return alreadyResult();
            }
            return r;
        } catch (Exception ex) {
            r.ok = false;
            r.message = "签到请求失败：" + safe(ex);
            return r;
        }
    }

    /** 再读一次签到页，确认是否已处于"今日已签到"状态 */
    private static boolean confirmSigned(String host, Http http, String plugin) {
        try {
            Http.Resp page = http.get("https://" + host + "/plugin.php?id=" + plugin);
            return page.ok() && !pluginMissing(page.text) && pageSaysSigned(page.text);
        } catch (Exception e) {
            return false;
        }
    }

    /** 站点原始返回转成一行短文本，仅用于日志排查 */
    private static String snippet(String s) {
        if (s == null) return "";
        String t = plain(s).replaceAll("\\s+", " ").trim();
        return t.length() > 160 ? t.substring(0, 160) + "…" : t;
    }

    private static boolean isSignSuccess(String text) {
        if (text == null) return false;
        String t = text.replaceAll("\\s+", "");
        if (t.isEmpty()) return false;
        // 明确写着失败/错误的，绝不算成功
        if (t.contains("失败") || t.contains("错误") || t.contains("异常")) return false;
        return t.contains("签到成功") || t.contains("签到完成") || t.contains("恭喜")
                || t.contains("获得") || t.contains("奖励") || t.contains("已签到");
    }

    /** 读取金钱与 uid */
    public static Info userInfo(String host, Http http) {
        Info info = new Info();
        try {
            Http.Resp resp = http.get("https://" + host + "/home.php?mod=spacecp&ac=credit&showcredit=1");
            if (!resp.ok()) return info;
            Matcher m = MONEY.matcher(resp.text);
            if (!m.find()) {
                m = MONEY_ALT.matcher(resp.text);
                if (!m.find()) m = null;
            }
            if (m != null) info.money = m.group(1);
            Matcher u = UID.matcher(resp.text);
            if (u.find()) info.uid = u.group(1);
        } catch (Exception ignored) {
        }
        return info;
    }

    /** 访问带 fromuid 的推广地址（脚本中的"推广奖励"步骤）
     *  与上游一致：不带 Cookie、以游客身份访问，并附带 Referer。返回是否访问成功。 */
    public static boolean promotion(String host, String uid) {
        if (uid == null || uid.isEmpty()) return false;
        try {
            Http http = new Http();
            http.setReferer("https://" + host + "/fromuid=" + uid);
            Http.Resp resp = http.get("https://" + host + "/?fromuid=" + uid);
            return resp.ok();
        } catch (Exception e) {
            return false;
        }
    }

    /** 邮箱密码 + 验证码（OCR）登录，成功后 Cookie 保存在 http 中 */
    public static LoginResult login(String host, Http http, String email, String password, String ocrUrl) {
        LoginResult r = new LoginResult();
        if (ocrUrl == null || ocrUrl.trim().isEmpty()) {
            r.message = "未配置验证码识别服务，无法使用邮箱密码登录";
            return r;
        }
        try {
            String paramUrl = "https://" + host + "/member.php?mod=logging&action=login"
                    + "&infloat=yes&frommessage&inajax=1&ajaxtarget=messagelogin";
            Http.Resp page = http.get(paramUrl);
            if (!page.ok()) {
                r.message = "打开登录页失败（HTTP " + page.code + "）";
                return r;
            }
            Matcher fm = FORM_HASH.matcher(page.text);
            Matcher sm = SEC_CODE_HASH.matcher(page.text);
            Matcher lm = LOGIN_HASH.matcher(page.text);
            if (!fm.find() || !sm.find() || !lm.find()) {
                r.message = "未能解析登录参数，站点结构可能已变化";
                return r;
            }
            String formhash = fm.group(1);
            String seccodehash = sm.group(1);
            String loginhash = lm.group(1);

            String captcha = null;
            for (int i = 0; i < 3; i++) {
                String img = captchaImage(host, seccodehash, http);
                if (img == null) {
                    r.message = "获取验证码图片失败";
                    return r;
                }
                String text = ocr(img, ocrUrl.trim());
                if (text == null || text.trim().isEmpty()) {
                    r.message = "验证码识别失败，请检查 OCR 服务地址";
                    return r;
                }
                if (checkCaptcha(host, text, http, seccodehash)) {
                    captcha = text;
                    break;
                }
                try {
                    Thread.sleep(1200);
                } catch (InterruptedException ignored) {
                }
            }
            if (captcha == null) {
                r.message = "验证码校验连续失败，请稍后重试";
                return r;
            }

            String url = "https://" + host + "/member.php?mod=logging&action=login"
                    + "&loginsubmit=yes&loginhash=" + loginhash + "&inajax=1";
            String body = "formhash=" + formhash
                    + "&referer=" + enc("https://" + host + "/home.php?mod=spacecp&ac=credit&showcredit=1")
                    + "&loginfield=email&username=" + enc(email)
                    + "&password=" + enc(password)
                    + "&questionid=0&answer=&seccodehash=" + seccodehash
                    + "&seccodemodid=member::logging&seccodeverify=" + enc(captcha)
                    + "&cookietime=2592000";
            Http.Resp resp = http.postForm(url, body);
            String text = cdata(resp.text);
            if (text == null) text = resp.text;
            if (text != null && text.contains("欢迎您回来")) {
                r.ok = true;
                Matcher um = Pattern.compile("欢迎您回来，(.*?)，").matcher(text);
                r.message = um.find() ? ("登录成功：" + um.group(1)) : "登录成功";
                return r;
            }
            String hint = "";
            if (text != null) {
                if (text.contains("密码错误") || text.contains("用户名或密码")) hint = "账号或密码错误";
                else if (text.contains("验证码")) hint = "验证码错误";
                else if (text.contains("次数") || text.contains("稍后")) hint = "尝试过于频繁，请稍后再试";
            }
            r.message = hint.isEmpty() ? "登录失败，请检查账号密码或稍后重试" : hint;
            return r;
        } catch (Exception e) {
            r.message = "登录异常：" + safe(e);
            return r;
        }
    }

    private static String captchaImage(String host, String seccodehash, Http http) {
        try {
            int update = 10000 + (int) (Math.random() * 89999);
            String url = "https://" + host + "/misc.php?mod=seccode&update=" + update + "&idhash=" + seccodehash;
            Http.Resp resp = http.get(url);
            if (!resp.ok() || resp.data.length == 0) return null;
            return android.util.Base64.encodeToString(resp.data, android.util.Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean checkCaptcha(String host, String captcha, Http http, String seccodehash) {
        try {
            String url = "https://" + host + "/misc.php?mod=seccode&action=check&inajax=1"
                    + "&modid=member::logging&idhash=" + seccodehash + "&secverify=" + enc(captcha);
            Http.Resp resp = http.get(url);
            String text = cdata(resp.text);
            return text != null && text.contains("succeed");
        } catch (Exception e) {
            return false;
        }
    }

    /** 调用 ddddocr 兼容服务：POST image=<base64>，返回 {code:200, data:"abcd"} */
    private static String ocr(String base64Image, String ocrUrl) {
        try {
            Http http = new Http();
            Http.Resp resp = http.postForm(ocrUrl, "image=" + enc(base64Image));
            if (!resp.ok()) return null;
            org.json.JSONObject json = new org.json.JSONObject(resp.text);
            if (json.optInt("code", 0) != 200) return null;
            String data = json.optString("data", "");
            return data.isEmpty() ? null : data.trim();
        } catch (Exception e) {
            return null;
        }
    }

    private static String cdata(String html) {
        if (html == null) return null;
        Matcher m = CDATA.matcher(html);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    public static String safe(Exception e) {
        String m = e.getMessage();
        if (m == null) m = e.getClass().getSimpleName();
        if (m.length() > 120) m = m.substring(0, 120);
        return m;
    }
}
