package com.vision.iptv;

import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

final class Epg {
    static final long WEEK = 7 * 86_400_000L;
    private static final int V1 = 0x45504731, V2 = 0x45504732;
    private static final int MAX_ENTRIES = 300_000;
    private static final long MAX_CACHE = 48L * 1024 * 1024;
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Zs}_]+");

    static class Programme {
        String title = "", description = "";
        long start, end;
    }

    static class Selection {
        final SortedSet<String> ids = new TreeSet<>(), names = new TreeSet<>();

        void add(String id, String tvgName, String label) {
            if (id != null && !id.isEmpty()) ids.add(id);
            addName(tvgName);
            addName(label);
        }

        private void addName(String value) {
            String name = normalize(value);
            if (!name.isEmpty()) names.add(name);
        }

        boolean unrestricted() { return ids.isEmpty() && names.isEmpty(); }

        String cacheKey(String url, boolean economical) {
            StringBuilder key = new StringBuilder(url).append('\n').append(economical).append('\n');
            for (String id : ids) key.append('i').append(id.length()).append(':').append(id);
            for (String name : names) key.append('n').append(name.length()).append(':').append(name);
            return key.toString();
        }
    }

    final Map<String, List<Programme>> entries = new HashMap<>();
    private final Set<String> knownIds = new HashSet<>();
    private final Map<String, String> aliases = new HashMap<>();

    private static String normalize(String value) {
        return value == null ? "" : SPACES.matcher(value).replaceAll(" ").trim().toLowerCase(Locale.ROOT);
    }

    String channelId(String id, String tvgName, String label) {
        if (knownIds.contains(id) || entries.containsKey(id)) return id;
        String fromTag = aliases.get(normalize(tvgName));
        if (fromTag != null && !fromTag.isEmpty()) return fromTag;
        return aliases.getOrDefault(normalize(label), "");
    }

    private void addAlias(Selection selected, String id, String displayName) {
        String name = normalize(displayName);
        if (name.isEmpty() || (!selected.unrestricted() && !selected.names.contains(name))) return;
        knownIds.add(id);
        String previous = aliases.get(name);
        // Two different XMLTV channels with this name cannot safely share a schedule.
        aliases.put(name, previous == null || previous.equals(id) ? id : "");
    }

    private static final ThreadLocal<SimpleDateFormat[]> FORMATS = new ThreadLocal<SimpleDateFormat[]>() {
        @Override protected SimpleDateFormat[] initialValue() {
            SimpleDateFormat[] formats = {new SimpleDateFormat("yyyyMMddHHmmss", Locale.US),
                    new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)};
            for (SimpleDateFormat format : formats) {
                format.setTimeZone(TimeZone.getTimeZone("UTC"));
                format.setLenient(false);
            }
            return formats;
        }
    };

    static long time(String value) {
        if (value == null) return 0;
        String text = value.trim();
        int space = text.indexOf(' ');
        int digits = space < 0 ? text.length() : space;
        if (digits == 12) text = text.substring(0, 12) + "00" + text.substring(12);
        else if (digits != 14) return 0;
        ParsePosition pos = new ParsePosition(0);
        Date parsed = FORMATS.get()[space < 0 ? 0 : 1].parse(text, pos);
        return parsed != null && pos.getIndex() == text.length() ? parsed.getTime() : 0;
    }

    private static String cap(String text, int max) {
        if (text.length() <= max) return text;
        int cut = max - 1;
        if (cut > 0 && Character.isHighSurrogate(text.charAt(cut - 1))) cut--;
        return text.substring(0, cut) + "…";
    }

    private static void interrupted() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("EPG cancelled");
    }

    private boolean wants(Selection selected, String id) {
        return selected.unrestricted() || selected.ids.contains(id) || knownIds.contains(id);
    }

    private static boolean inWindow(long start, long end, long now) {
        return start > 0 && end > start && end > now - WEEK && start < now + WEEK;
    }

    private void sort() {
        for (List<Programme> items : entries.values()) items.sort(Comparator.comparingLong(p -> p.start));
    }

    static Epg load(String address, Selection selected, boolean economical) throws Exception {
        HttpURLConnection connection = NetworkPolicy.open(new URL(address), 15000, 30000, "VisionIPTV/1.0", false, null);
        try (BufferedInputStream raw = new BufferedInputStream(connection.getInputStream())) {
            raw.mark(2);
            boolean gzip = raw.read() == 31 && raw.read() == 139;
            raw.reset();
            try (InputStream stream = gzip ? new GZIPInputStream(raw) : raw) {
                XmlPullParser parser = Xml.newPullParser();
                parser.setInput(stream, null);
                return parse(parser, selected, economical, System.currentTimeMillis());
            }
        } finally {
            connection.disconnect();
        }
    }

    static Epg parse(XmlPullParser parser, Selection selected, boolean economical, long now) throws Exception {
        Epg guide = new Epg();
        String declared = null, channel = null;
        Programme item = null;
        int count = 0;
        boolean sawRoot = false;
        for (int event = parser.getEventType(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
            interrupted();
            String tag = parser.getName();
            if (event == XmlPullParser.START_TAG) {
                if (!sawRoot) {
                    if (!"tv".equals(tag)) throw new IOException("Expected an XMLTV guide");
                    sawRoot = true;
                }
                if ("channel".equals(tag)) {
                    declared = parser.getAttributeValue(null, "id");
                    if (declared != null && (selected.unrestricted() || selected.ids.contains(declared))) {
                        guide.knownIds.add(declared);
                    }
                } else if (declared != null && "display-name".equals(tag)) {
                    guide.addAlias(selected, declared, parser.nextText());
                } else if ("programme".equals(tag)) {
                    channel = parser.getAttributeValue(null, "channel");
                    item = null;
                    if (channel != null && guide.wants(selected, channel)) {
                        long start = time(parser.getAttributeValue(null, "start"));
                        long end = time(parser.getAttributeValue(null, "stop"));
                        if (inWindow(start, end, now)) {
                            item = new Programme();
                            item.start = start;
                            item.end = end;
                        }
                    }
                } else if (item != null && "title".equals(tag)) {
                    item.title = cap(parser.nextText(), 256);
                } else if (item != null && "desc".equals(tag)) {
                    item.description = cap(parser.nextText(), economical ? 192 : 1024);
                }
            } else if (event == XmlPullParser.END_TAG) {
                if ("channel".equals(tag)) declared = null;
                if ("programme".equals(tag) && item != null) {
                    if (++count > MAX_ENTRIES) throw new IOException("EPG too large");
                    guide.entries.computeIfAbsent(channel, k -> new ArrayList<>()).add(item);
                    item = null;
                }
            }
        }
        if (!sawRoot) throw new IOException("Empty guide");
        guide.sort();
        return guide;
    }

    static File cacheFile(File dir, String key) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
        StringBuilder name = new StringBuilder("epg_");
        for (byte b : hash) name.append(String.format(Locale.US, "%02x", b & 255));
        return new File(dir, name + ".bin");
    }

    private static int readCount(DataInputStream in) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > MAX_ENTRIES) throw new IOException("Invalid EPG cache");
        return count;
    }

    static Epg readCache(File file, Selection selected, boolean economical) throws IOException {
        long now = System.currentTimeMillis();
        if (!file.isFile() || file.length() > MAX_CACHE || now - file.lastModified() > WEEK) return null;
        Epg guide = new Epg();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            int version = in.readInt();
            if (version != V2 && version != V1) return null;
            if (version == V2) {
                int ids = readCount(in);
                for (int i = 0; i < ids; i++) guide.knownIds.add(in.readUTF());
                int names = readCount(in);
                for (int i = 0; i < names; i++) guide.aliases.put(in.readUTF(), in.readUTF());
            }
            int count = readCount(in);
            for (int i = 0; i < count; i++) {
                if ((i & 255) == 0) interrupted();
                String id = in.readUTF();
                Programme item = new Programme();
                item.start = in.readLong();
                item.end = in.readLong();
                item.title = cap(in.readUTF(), 256);
                item.description = cap(in.readUTF(), economical ? 192 : 1024);
                if (guide.wants(selected, id) && inWindow(item.start, item.end, now)) {
                    guide.entries.computeIfAbsent(id, k -> new ArrayList<>()).add(item);
                }
            }
        }
        guide.sort();
        return guide;
    }

    void writeCache(File file) throws IOException {
        File tmp = File.createTempFile("epg_", ".tmp", file.getParentFile());
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
                out.writeInt(V2);
                out.writeInt(knownIds.size());
                for (String id : knownIds) out.writeUTF(id);
                out.writeInt(aliases.size());
                for (Map.Entry<String, String> alias : aliases.entrySet()) {
                    out.writeUTF(alias.getKey());
                    out.writeUTF(alias.getValue());
                }
                int count = 0;
                for (List<Programme> items : entries.values()) count += items.size();
                out.writeInt(count);
                for (Map.Entry<String, List<Programme>> channel : entries.entrySet()) {
                    interrupted();
                    for (Programme item : channel.getValue()) {
                        out.writeUTF(channel.getKey());
                        out.writeLong(item.start);
                        out.writeLong(item.end);
                        out.writeUTF(item.title);
                        out.writeUTF(item.description);
                    }
                }
            }
            if (tmp.length() > MAX_CACHE) return;
            interrupted();
            if (!tmp.renameTo(file)) throw new IOException("Cache rename failed");
            File[] old = file.getParentFile().listFiles((d, n) -> n.startsWith("epg_") && n.endsWith(".bin")
                    && !n.equals(file.getName()));
            if (old != null) for (File other : old) other.delete();
        } finally {
            tmp.delete();
        }
    }

    List<Programme> forChannel(String id) { return entries.getOrDefault(id, Collections.emptyList()); }

    Programme current(String id) {
        long now = System.currentTimeMillis();
        List<Programme> items = forChannel(id);
        int lo = 0, hi = items.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (items.get(mid).start <= now) lo = mid + 1;
            else hi = mid;
        }
        for (int i = lo - 1; i >= 0; i--) {
            Programme p = items.get(i);
            if (p.end > now) return p;
            if (now - p.start > 86_400_000L) break;
        }
        return null;
    }
}
