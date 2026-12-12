package com.vision.iptv;

import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/** Bookmarks retain the programme description even after the guide cache is refreshed. */
final class ProgrammeList {
    private static final String KEY = "bookmarkedProgrammes";

    private static JSONArray saved(MainActivity app) throws JSONException {
        return new JSONArray(app.prefs.getString(KEY, "[]"));
    }

    private static int index(JSONArray list, MainActivity.Channel channel, long start) {
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item != null && item.optLong("start") == start && channel.url.equals(item.optString("channel"))) return i;
        }
        return -1;
    }

    static String action(MainActivity app, MainActivity.Channel channel, Epg.Programme programme) {
        try {
            if (index(saved(app), channel, programme.start) >= 0)
                return app.tr("Убрать из моего списка", "Remove from my list");
        } catch (JSONException ignored) { }
        return app.tr("В мой список", "Add to my list");
    }

    static void toggle(MainActivity app, MainActivity.Channel channel, Epg.Programme programme) {
        if (app.kidsMode()) { app.kidsNotice(); return; }
        try {
            JSONArray list = saved(app);
            int i = index(list, channel, programme.start);
            if (i >= 0) list.remove(i);
            else list.put(new JSONObject().put("channel", channel.url).put("start", programme.start)
                    .put("end", programme.end).put("title", programme.title).put("description", programme.description));
            app.prefs.edit().putString(KEY, list.toString()).apply();
            Toast.makeText(app, i >= 0 ? app.tr("Передача удалена", "Programme removed")
                    : app.tr("Передача сохранена", "Programme saved"), Toast.LENGTH_SHORT).show();
        } catch (JSONException e) { error(app); }
    }

    static void open(MainActivity app) {
        if (app.kidsMode()) { app.kidsNotice(); return; }
        MenuPanel panel = new MenuPanel(app).setTitle(app.tr("Мой список", "My list"));
        try {
            JSONArray list = saved(app);
            Map<String, MainActivity.Channel> channels = new HashMap<>();
            for (MainActivity.Channel ch : app.channels)
                if (!app.hidden(ch) && !app.locked(ch)) channels.put(ch.url, ch);
            ArrayList<String> labels = new ArrayList<>();
            ArrayList<Runnable> actions = new ArrayList<>();
            DateFormat date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
            for (int i = list.length()-1; i >= 0; i--) {
                JSONObject item = list.optJSONObject(i);
                if (item == null) continue;
                MainActivity.Channel channel = channels.get(item.optString("channel"));
                if (channel == null) continue;
                Epg.Programme p = new Epg.Programme();
                p.start = item.optLong("start");
                p.end = item.optLong("end");
                p.title = item.optString("title");
                p.description = item.optString("description");
                labels.add(p.title + "\n" + channel.name + "  ·  " + date.format(new Date(p.start)));
                actions.add(() -> app.programmeDetails(channel, p, app::closeGrid));
            }
            if (labels.isEmpty()) panel.setMessage(app.tr("Откройте описание передачи и выберите «В мой список».",
                    "Open a programme description and select Add to my list."));
            else panel.setItems(labels.toArray(new String[0]), (d,i) -> actions.get(i).run());
            panel.show();
        } catch (JSONException e) { error(app); }
    }

    private static void error(MainActivity app) {
        Toast.makeText(app, app.tr("Не удалось прочитать мой список", "Could not read my list"), Toast.LENGTH_SHORT).show();
    }
}
