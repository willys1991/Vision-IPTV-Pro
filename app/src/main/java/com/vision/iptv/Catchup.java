package com.vision.iptv;

import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Catchup {
    static final Catchup NONE = new Catchup("", 0);
    private static final long DAY = 86_400_000L;
    private static final Pattern TOKEN = Pattern.compile("\\$?\\{([a-z]+)(?::([0-9]+))?\\}");
    private static final Pattern POSITION = Pattern.compile("\\$?\\{(?:utc|start|utcend|end|offset(?::[0-9]+)?)\\}");
    private static final Pattern FLUSSONIC_HLS = Pattern.compile("/(index|playlist|mono|video[0-9]+)(\\.fmp4)?\\.m3u8$");

    private final String template;
    final int days;

    private Catchup(String template, int days) {
        this.template = template;
        this.days = days;
    }

    static Catchup from(String live, String mode, String source, String fallback, int days) {
        mode = mode.trim().toLowerCase(Locale.ROOT);
        if (days <= 0 || mode.equals("none") || mode.equals("disabled")) return NONE;

        String template = source.trim();
        if (template.isEmpty()) template = fallback.trim();
        if (template.isEmpty() && mode.equals("shift")) template = "?utc={utc}&lutc={lutc}";
        if (template.isEmpty() && (mode.equals("fs") || mode.equals("flussonic"))) {
            template = flussonic(live);
        }
        if (template.isEmpty()) return NONE;

        int hash = live.indexOf('#');
        String base = hash < 0 ? live : live.substring(0, hash);
        if (template.startsWith("{url}?") || template.startsWith("{url}&")) template = template.substring(5);
        if (template.startsWith("?") || template.startsWith("&")) {
            String separator = base.endsWith("?") || base.endsWith("&") ? "" : base.contains("?") ? "&" : "?";
            template = base + separator + template.substring(1);
        } else if (template.contains("{url}")) {
            template = template.replace("{url}", base);
        } else if (mode.equals("append") && !source.isEmpty() && !template.contains("://")) {
            template = base + template;
        }

        int fragment = template.indexOf('#');
        if (fragment >= 0) template = template.substring(0, fragment);
        if (!POSITION.matcher(template).find()) return NONE;
        Catchup result = new Catchup(template, days);
        return validHttpUrl(result.expand(1000, 1060, 1200)) ? result : NONE;
    }

    private static String flussonic(String live) {
        int suffix = live.split("[?#]", 2)[0].length();
        String path = live.substring(0, suffix);
        Matcher endpoint = FLUSSONIC_HLS.matcher(path);
        if (!endpoint.find()) return "";
        String name = endpoint.group(1).equals("playlist") ? "index" : endpoint.group(1);
        String extension = endpoint.group(2) == null ? ".m3u8" : ".fmp4.m3u8";
        return path.substring(0, endpoint.start()) + "/" + name + "-{utc}-{duration}" + extension
                + live.substring(suffix);
    }

    static boolean validHttpUrl(String address) {
        if (address == null) return false;
        try {
            URL url = new URL(address);
            url.toURI();
            return ("https".equals(url.getProtocol()) || "http".equals(url.getProtocol()))
                    && !url.getHost().isEmpty() && url.getUserInfo() == null;
        } catch (Exception invalid) {
            return false;
        }
    }

    boolean canPlay(long start, long end, long now) {
        return days > 0 && start > 0 && end > start && end <= now && now - start <= days * DAY;
    }

    String url(long start, long end, long now) {
        return canPlay(start, end, now) ? expand(start / 1000, end / 1000, now / 1000) : null;
    }

    private String expand(long start, long end, long now) {
        Matcher matcher = TOKEN.matcher(template);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String token = matcher.group(1);
            long value;
            switch (token) {
                case "start": case "utc": value = start; break;
                case "end": case "utcend": value = end; break;
                case "lutc": case "now": case "timestamp": value = now; break;
                case "duration": value = end - start; break;
                case "offset": value = now - start; break;
                default: return null;
            }
            if (matcher.group(2) != null) {
                if (!token.equals("duration") && !token.equals("offset")) return null;
                try {
                    long divisor = Long.parseLong(matcher.group(2));
                    if (divisor == 0) return null;
                    value /= divisor;
                } catch (NumberFormatException invalid) {
                    return null;
                }
            }
            matcher.appendReplacement(result, Long.toString(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }
}
