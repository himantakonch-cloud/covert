package com.assamconverter.scanner;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Works out what a scanned QR code (or barcode) holds, so the app can show it plainly
 * before anything is opened: a link, a UPI payment, a WiFi password, a phone number, text…
 * Plain Java (no Android classes) so it can be tested on a computer.
 */
final class Qr {
    static final String LINK = "link", UPI = "upi", WIFI = "wifi", PHONE = "phone", EMAIL = "email",
            SMS = "sms", PLACE = "place", CONTACT = "contact", PRODUCT = "product", TEXT = "text";

    /** what the code holds, ready to show */
    static final class Info {
        String kind = TEXT;
        String title = "Text";          // e.g. "Website link"
        String main = "";               // the big line: domain, payee name, network name…
        String raw = "";                // exactly what the code says
        String open;                    // what "Open" should launch (a URI), or null
        String openLabel;               // e.g. "Open link", "Pay with UPI app"
        String copy;                    // what "Copy" copies
        String copyLabel = "Copy";
        final Map<String, String> rows = new LinkedHashMap<>();   // label → value, shown as a small table
        final List<String> warnings = new ArrayList<>();          // shown in amber
        String note;                                              // shown in grey
    }

    private Qr() {}

    private static final String[] SHORTENERS = {"bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "rb.gy",
            "shorturl.at", "ow.ly", "rebrand.ly", "tiny.cc", "s.id", "v.gd", "t.ly", "short.gy", "bitly.com", "lnkd.in", "buff.ly"};

    static Info read(String raw) {
        Info i = new Info();
        if (raw == null) raw = "";
        i.raw = raw;
        i.copy = raw;
        String s = raw.trim();
        String low = s.toLowerCase(Locale.ROOT);

        if (low.startsWith("http://") || low.startsWith("https://") || low.matches("^www\\.[^\\s]+\\.[a-z]{2,}.*")) return link(i, s);
        if (low.startsWith("upi://")) return upi(i, s);
        if (low.startsWith("wifi:")) return wifi(i, s);
        if (low.startsWith("tel:")) return phone(i, s.substring(4));
        if (low.startsWith("mailto:")) return email(i, s);
        if (low.startsWith("smsto:") || low.startsWith("sms:")) return sms(i, s);
        if (low.startsWith("geo:")) return place(i, s);
        if (low.startsWith("begin:vcard") || low.startsWith("mecard:")) return contact(i, s);
        if (s.matches("^\\d{8,14}$")) {
            i.kind = PRODUCT; i.title = "Product barcode"; i.main = s;
            i.open = "https://www.google.com/search?q=" + s; i.openLabel = "Search the web";
            i.note = "This is a product number. Searching it may show what the product is.";
            return i;
        }
        if (s.matches("^\\+?[0-9][0-9 \\-]{6,16}$")) return phone(i, s);

        i.kind = TEXT; i.title = "Text"; i.main = s.isEmpty() ? "(empty code)" : s;
        i.copyLabel = "Copy text";
        return i;
    }

    // ------------------------------------------------------------------ kinds

    private static Info link(Info i, String s) {
        String url = s.toLowerCase(Locale.ROOT).startsWith("www.") ? "https://" + s : s;
        i.kind = LINK; i.title = "Website link";
        i.open = url; i.openLabel = "Open link";
        i.copy = url; i.copyLabel = "Copy link";
        String host = "", scheme = "";
        try {
            URI u = new URI(url.replace(" ", "%20"));
            host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (u.getRawUserInfo() != null)
                i.warnings.add("The link hides a name before \"@\". The real website is " + host + ".");
        } catch (Exception e) {
            int a = url.indexOf("://");
            host = a > 0 ? url.substring(a + 3).split("[/?#]")[0].toLowerCase(Locale.ROOT) : "";
            scheme = a > 0 ? url.substring(0, a).toLowerCase(Locale.ROOT) : "";
        }
        String shown = host.startsWith("www.") ? host.substring(4) : host;
        i.main = shown.isEmpty() ? url : shown;
        if ("http".equals(scheme)) i.warnings.add("Not a secure link (http). Don't type passwords or card details on it.");
        if (host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")) i.warnings.add("The link goes to a bare number address, not a named website.");
        if (host.contains("xn--")) i.warnings.add("The web address uses look-alike letters. Check it carefully.");
        for (String sh : SHORTENERS) if (host.equals(sh) || host.endsWith("." + sh)) {
            i.warnings.add("Short link — the real website is hidden until you open it.");
            break;
        }
        if (host.endsWith("assamconverter.com")) i.note = "This is an Assam Converter page.";
        return i;
    }

    private static Info upi(Info i, String s) {
        Map<String, String> q = query(s);
        String pa = q.getOrDefault("pa", ""), pn = q.getOrDefault("pn", ""), am = q.getOrDefault("am", ""), tn = q.getOrDefault("tn", "");
        i.kind = UPI; i.title = "UPI payment";
        i.main = !pn.isEmpty() ? pn : !pa.isEmpty() ? pa : "Unknown payee";
        if (!pa.isEmpty()) i.rows.put("UPI ID", pa);
        if (!pn.isEmpty() && !pa.isEmpty()) i.rows.put("Name", pn);
        if (!am.isEmpty()) i.rows.put("Amount", "₹ " + am);
        if (!tn.isEmpty()) i.rows.put("Note", tn);
        i.open = s; i.openLabel = "Pay with UPI app";
        i.copy = pa.isEmpty() ? s : pa; i.copyLabel = pa.isEmpty() ? "Copy" : "Copy UPI ID";
        if (pa.isEmpty()) i.warnings.add("This payment code has no UPI ID.");
        i.note = "Check the name in your UPI app before you pay.";
        return i;
    }

    private static Info wifi(Info i, String s) {
        Map<String, String> f = fields(s.substring(5));
        String ssid = f.getOrDefault("S", ""), pass = f.getOrDefault("P", ""), type = f.getOrDefault("T", "");
        i.kind = WIFI; i.title = "WiFi network";
        i.main = ssid.isEmpty() ? "WiFi" : ssid;
        i.rows.put("Network", ssid);
        if (!pass.isEmpty()) i.rows.put("Password", pass);
        i.rows.put("Security", type.isEmpty() || type.equalsIgnoreCase("nopass") ? "Open (no password)" : type.toUpperCase(Locale.ROOT));
        i.copy = pass.isEmpty() ? ssid : pass; i.copyLabel = pass.isEmpty() ? "Copy name" : "Copy password";
        i.note = "Copy the password, then pick \"" + (ssid.isEmpty() ? "the network" : ssid) + "\" in your phone's WiFi settings.";
        return i;
    }

    private static Info phone(Info i, String num) {
        num = num.trim();
        i.kind = PHONE; i.title = "Phone number"; i.main = num;
        i.open = "tel:" + num.replaceAll("[^0-9+]", ""); i.openLabel = "Call";
        i.copy = num; i.copyLabel = "Copy number";
        return i;
    }

    private static Info email(Info i, String s) {
        String addr = s.substring(7).split("\\?")[0];
        Map<String, String> q = query(s);
        addr = dec(addr.replace("+", "%2B"));
        i.kind = EMAIL; i.title = "Email address"; i.main = addr;
        if (q.containsKey("subject")) i.rows.put("Subject", q.get("subject"));
        i.open = s; i.openLabel = "Write email";
        i.copy = addr; i.copyLabel = "Copy address";
        return i;
    }

    private static Info sms(Info i, String s) {
        String body = s.substring(s.indexOf(':') + 1);
        String num = body, msg = "";
        int k = body.indexOf(':');
        if (k >= 0) { num = body.substring(0, k); msg = body.substring(k + 1); }
        i.kind = SMS; i.title = "Text message"; i.main = num;
        if (!msg.isEmpty()) i.rows.put("Message", msg);
        i.open = "smsto:" + num; i.openLabel = "Send SMS";
        i.copy = num; i.copyLabel = "Copy number";
        return i;
    }

    private static Info place(Info i, String s) {
        String ll = s.substring(4).split("\\?")[0];
        i.kind = PLACE; i.title = "Map location"; i.main = ll;
        i.open = s; i.openLabel = "Open in Maps";
        i.copy = ll; i.copyLabel = "Copy location";
        return i;
    }

    private static Info contact(Info i, String s) {
        String name = "", tel = "", mail = "";
        boolean me = s.toLowerCase(Locale.ROOT).startsWith("mecard:");
        if (me) {
            Map<String, String> f = fields(s.substring(7));
            name = f.getOrDefault("N", "").replace(",", " ").trim(); tel = f.getOrDefault("TEL", ""); mail = f.getOrDefault("EMAIL", "");
        } else {
            for (String line : s.split("\\r?\\n")) {
                String u = line.toUpperCase(Locale.ROOT);
                String v = line.contains(":") ? line.substring(line.indexOf(':') + 1).trim() : "";
                if (u.startsWith("FN") && name.isEmpty()) name = v;
                else if (u.startsWith("N:") && name.isEmpty()) name = v.replace(";", " ").trim();
                else if (u.startsWith("TEL") && tel.isEmpty()) tel = v;
                else if (u.startsWith("EMAIL") && mail.isEmpty()) mail = v;
            }
        }
        i.kind = CONTACT; i.title = "Contact card"; i.main = name.isEmpty() ? "Contact" : name;
        if (!tel.isEmpty()) i.rows.put("Phone", tel);
        if (!mail.isEmpty()) i.rows.put("Email", mail);
        if (!tel.isEmpty()) { i.open = "tel:" + tel.replaceAll("[^0-9+]", ""); i.openLabel = "Call"; }
        i.copy = tel.isEmpty() ? s : tel; i.copyLabel = tel.isEmpty() ? "Copy" : "Copy number";
        return i;
    }

    // ------------------------------------------------------------------ helpers

    private static Map<String, String> query(String s) {
        Map<String, String> m = new LinkedHashMap<>();
        int q = s.indexOf('?');
        if (q < 0) return m;
        for (String kv : s.substring(q + 1).split("&")) {
            int e = kv.indexOf('=');
            if (e <= 0) continue;
            m.put(kv.substring(0, e).toLowerCase(Locale.ROOT), dec(kv.substring(e + 1)));
        }
        return m;
    }

    /** WIFI:S:name;T:WPA;P:pass;;  — values may escape ; , : \ with a backslash */
    private static Map<String, String> fields(String s) {
        Map<String, String> m = new LinkedHashMap<>();
        StringBuilder key = new StringBuilder(), val = new StringBuilder();
        boolean inVal = false;
        for (int k = 0; k < s.length(); k++) {
            char ch = s.charAt(k);
            if (ch == '\\' && k + 1 < s.length()) { (inVal ? val : key).append(s.charAt(++k)); continue; }
            if (!inVal && ch == ':') { inVal = true; continue; }
            if (ch == ';') {
                if (key.length() > 0) m.put(key.toString().trim().toUpperCase(Locale.ROOT), val.toString());
                key.setLength(0); val.setLength(0); inVal = false; continue;
            }
            (inVal ? val : key).append(ch);
        }
        if (key.length() > 0) m.put(key.toString().trim().toUpperCase(Locale.ROOT), val.toString());
        return m;
    }

    private static String dec(String s) {
        try { return URLDecoder.decode(s, StandardCharsets.UTF_8.name()); }
        catch (Exception e) { return s; }
    }
}
