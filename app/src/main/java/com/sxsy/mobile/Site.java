package com.sxsy.mobile;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 尚香书苑（Discuz + k_misign 插件）签到逻辑。
 * 与上游脚本 尚香书苑.py 的请求顺序、参数、判据保持一致。
 */
public class Site {

    private static final Pattern HOST_PATTERN = Pattern.compile("href=\"https://([^/\"]+)");
    private static final Pattern FORM_HASH = Pattern.compile("name=\"formhash\" value=\"([a-zA-Z0-9]{8})\"");
    private static final Pattern SEC_CODE_HASH = Pattern.compile("seccode_([a-zA-Z0-9]{6})");
    private static final Pattern LOGIN_HASH = Pattern.compile("main_messaqge_([a-zA-Z0-9]{5})");
    private static final Pattern CDATA = Pattern.compile("<!\\[CDATA\\[(.*?)\\]\\]>", Pattern.DOTALL);
    private static final Pattern SIGN_FORM_HASH = Pattern.compile("formhash=([a-zA-Z0-9]{8})");
    private static final Pattern MONEY = Pattern.compile("金钱:\\s*</em>(\\d+)");
    private static final Pattern MONEY_ALT = Pattern.compile("金钱[：:]?\\s*</em>\\s*(?:<[^>]+>\\s*)*(\\d+)");
    private static final Pattern UID = Pattern.compile("uid=(\\d+)");
    private static final Pattern USERNAME_TITLE = Pattern.compile("<title>\\s*([^<>]{1,24}?)\\s*的个人空间");
    private static final Pattern USERNAME_MT = Pattern.compile("class=\"[^\"]*\\bmt\\b[^\"]*\"[^>]*>\\s*([^<>]{1,24}?)\\s*<");

    public static class SignResult {
        public boolean ok;
        /** 今日已经签到过（按成功处理，参考 wb-checkin-android 的 already 语义） */
        public boolean already;
        public String message = "";
        /** 站点原始返回（已转纯文本、截断），仅用于日志排查 */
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
        if (html.toLowerCase(java.util.Locale.ROOT).contains("operation=qiandao")) return false;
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

    /** 签到 */
    public static SignResult sign(String host, Http http) {
        SignResult r = new SignResult();

        // 先取签到页：既拿 formhash，也用于判断登录态与"今天是否已签"
        Http.Resp page;
        String hash = null;
        try {
            page = http.get("https://" + host + "/plugin.php?id=k_misign:sign");
            if (page.ok()) {
                // 页面已经写着"今日已签到"：不再发签到请求，直接按成功处理
                if (pageSaysSigned(page.text)) return alreadyResult();
                Matcher m = SIGN_FORM_HASH.matcher(page.text);
                if (m.find()) hash = m.group(1);
            }
        } catch (Exception e) {
            r.ok = false;
            r.message = "签到页请求失败：" + safe(e);
            return r;
        }

        if (hash == null) {
            if (!page.ok()) {
                r.needLogin = true;
                r.message = "签到页打不开（HTTP " + page.code + "）";
                return r;
            }
            if (notLoggedIn(page.text)) {
                r.needLogin = true;
                r.message = "Cookie 已失效，需要重新登录";
                return r;
            }
            r.needLogin = true;
            r.message = "获取签到参数失败，Cookie 可能已失效";
            return r;
        }

        try {
            String url = "https://" + host + "/plugin.php?id=k_misign:sign&operation=qiandao"
                    + "&format=global_usernav_extra&formhash=" + hash + "&inajax=1&ajaxtarget=k_misign_topb";
            Http.Resp resp = http.get(url);
            String text = cdata(resp.text);
            if (text == null) {
                r.raw = snippet(resp.text);
                if (notLoggedIn(resp.text)) {
                    r.ok = false;
                    r.needLogin = true;
                    r.message = "Cookie 已失效，需要重新登录";
                } else {
                    r.ok = false;
                    r.message = "签到响应异常（HTTP " + resp.code + "）";
                }
                // 响应看不懂时，再读一次签到页确认状态
                if (confirmSigned(host, http)) return alreadyResult();
                return r;
            }
            String message = plain(text);
            r.raw = snippet(text);
            if (isAlreadySigned(message)) return alreadyResult();
            r.message = message;
            r.ok = isSignSuccess(message);
            if (!r.ok) {
                if (message.isEmpty()) r.message = "签到响应异常（HTTP " + resp.code + "）";
                // 站点措辞没认出来时，回到签到页再确认一次，避免把"已签过"显示成失败
                if (confirmSigned(host, http)) return alreadyResult();
            }
            return r;
        } catch (Exception e) {
            r.ok = false;
            r.message = "签到请求失败：" + safe(e);
            return r;
        }
    }

    /** 再读一次签到页，确认是否已处于"今日已签到"状态 */
    private static boolean confirmSigned(String host, Http http) {
        try {
            Http.Resp page = http.get("https://" + host + "/plugin.php?id=k_misign:sign");
            return page.ok() && pageSaysSigned(page.text);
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
