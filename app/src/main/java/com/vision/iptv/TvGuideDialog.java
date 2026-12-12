package com.vision.iptv;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.*;
import androidx.media3.ui.PlayerView;
import java.text.SimpleDateFormat;
import java.util.*;

final class TvGuideDialog extends Dialog {
    private static final long SLOT = 30 * 60_000L;
    private static final int INK = 0xffedf3fa, MUTED = 0xffc6c6c6, ACCENT = 0xff70bcf4;
    private final MainActivity app;
    private final SimpleDateFormat clock, date;
    private final int pageSize;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinearLayout root, header, rows;
    private final FrameLayout table;
    private final ScrollView scroll;
    private final View nowLine;
    private final GuideNavigation navigation;
    private final PlayerView livePreview;
    private final Button previousPage, nextPage, previousTime, nextTime, dateButton;
    private final TextView title, metadata, description, counter;
    private final Runnable clockTick = this::tick;
    private int page, slots, nameWidth, timelineWidth;
    private long start, nextStateChange = Long.MAX_VALUE;
    private boolean firstLayout = true;
    private MainActivity.Channel selectedChannel;
    private Epg.Programme selectedProgramme;
    private Button preferred;

    TvGuideDialog(MainActivity app, long when, int initialPage) {
        super(app);
        this.app = app;
        pageSize = app.lightMode() ? 8 : 12;
        page = initialPage;
        Locale locale = app.english() ? Locale.ENGLISH : new Locale("ru");
        clock = new SimpleDateFormat("HH:mm", locale);
        date = new SimpleDateFormat("EEE, d MMM", locale);
        slots = slotCount(app.getResources().getDisplayMetrics().widthPixels);
        start = when - Math.floorMod(when, SLOT);
        if (slots >= 4 && Math.abs(when - System.currentTimeMillis()) < 60_000) start -= SLOT;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        root = column();
        root.setPadding(dp(10), dp(4), dp(10), dp(4));
        root.setBackgroundColor(app.menuSurfaceColor());
        FrameLayout host = new FrameLayout(app);
        host.addView(root, new FrameLayout.LayoutParams(-1, -1));
        navigation = app.mobileUi ? null : new GuideNavigation(app, host, root, this::resetFilteredGrid);
        setContentView(host);
        app.applyDialogMotion(this);

        LinearLayout overview = new LinearLayout(app);
        overview.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(overview);
        livePreview = app.mobileUi || app.current == null || app.locked(app.current)
                || (app.kidsMode() && (!app.kidsAllowed(app.current) || !app.kidsTimeAllowed())) ? null : new PlayerView(app);
        if (livePreview != null) {
            livePreview.setUseController(false);
            livePreview.setFocusable(false);
            livePreview.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            livePreview.setContentDescription(app.current.name);
            overview.addView(livePreview, new LinearLayout.LayoutParams(dp(160), dp(90)));
        }
        LinearLayout info = column();
        info.setPadding(dp(8), 0, 0, 0);
        overview.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout heading = new LinearLayout(app);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        info.addView(heading);
        title = new TextView(app);
        title.setTextSize(app.mobileUi ? 20 : 24);
        title.setTextColor(INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = action(heading, tr("Назад", "Back"), this::dismiss);
        close.setLayoutParams(new LinearLayout.LayoutParams(dp(78), dp(44)));
        metadata = app.infoText(info, 13, ACCENT);
        description = app.infoText(info, 14, MUTED);
        description.setMaxLines(2);
        description.setMinLines(1);

        LinearLayout toolbar = new LinearLayout(app);
        root.addView(toolbar);
        previousTime = action(toolbar, "‹", () -> moveTime(-1));
        previousTime.setContentDescription(tr("Предыдущее время", "Earlier programmes"));
        dateButton = action(toolbar, "", this::pickDate);
        LinearLayout.LayoutParams dateWidth = (LinearLayout.LayoutParams) dateButton.getLayoutParams();
        dateWidth.weight = 2;
        dateButton.setLayoutParams(dateWidth);
        action(toolbar, tr("Сейчас", "Now"), this::goToNow);
        nextTime = action(toolbar, "›", () -> moveTime(1));
        nextTime.setContentDescription(tr("Следующее время", "Later programmes"));

        header = new LinearLayout(app);
        root.addView(header);
        table = new FrameLayout(app);
        root.addView(table, new LinearLayout.LayoutParams(-1, 0, 1));
        scroll = new ScrollView(app);
        scroll.setFillViewport(true);
        rows = column();
        scroll.addView(rows);
        table.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        nowLine = new View(app);
        nowLine.setBackgroundColor(ACCENT);
        nowLine.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        table.addView(nowLine, new FrameLayout.LayoutParams(Math.max(1, dp(1)), -1));

        LinearLayout paging = new LinearLayout(app);
        root.addView(paging);
        previousPage = action(paging, tr("‹ Каналы", "‹ Channels"), () -> changePage(-1));
        counter = new TextView(app);
        counter.setTextColor(MUTED);
        counter.setGravity(Gravity.CENTER);
        paging.addView(counter, new LinearLayout.LayoutParams(0, -1, 1));
        nextPage = action(paging, tr("Каналы ›", "Channels ›"), () -> changePage(1));

        table.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft && right > left) table.post(this::refresh);
        });
    }

    @Override protected void onStart() {
        super.onStart();
        if (livePreview != null) PlayerView.switchTargetView(app.player, app.video, livePreview);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(app.themeColor()));
            window.setLayout(-1, -1);
        }
        tick();
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (navigation != null && navigation.handle(event)) return true;
        if (event.getAction() == android.view.KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && !app.mobileUi) {
            int key = event.getKeyCode();
            if (key == android.view.KeyEvent.KEYCODE_MENU && app.prefs.getInt("remote_0",app.remoteDefault(0)) == 14) {
                app.mainMenu();
                return true;
            }
            View focused = getCurrentFocus();
            if (key == android.view.KeyEvent.KEYCODE_DPAD_LEFT && focused != null
                    && focused.getTag() instanceof MainActivity.Channel) {
                pickGroup();
                return true;
            }
            if (key == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && focused != null
                    && focused.getTag() instanceof Epg.Programme && nextTime.isEnabled()) {
                FrameLayout track = (FrameLayout) focused.getParent();
                if (track.indexOfChild(focused) == track.getChildCount() - 1) {
                    long nextStart = start + slots * SLOT;
                    selectedProgramme = null;
                    for (Epg.Programme p : app.epg.forChannel(app.epgId(selectedChannel))) {
                        if (p.end > nextStart) { selectedProgramme = p; break; }
                    }
                    start = Math.min(nextStart, Math.floorDiv(System.currentTimeMillis() + Epg.WEEK, SLOT) * SLOT);
                    refresh();
                    return true;
                }
            }
            if (focused != null && pageAtEdge(focused, key)) return true;
            if (key == android.view.KeyEvent.KEYCODE_CHANNEL_UP || key == android.view.KeyEvent.KEYCODE_PAGE_UP) {
                changePage(-1);
                return true;
            }
            if (key == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN || key == android.view.KeyEvent.KEYCODE_PAGE_DOWN) {
                changePage(1);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onStop() {
        handler.removeCallbacks(clockTick);
        if (livePreview != null && livePreview.getPlayer() != null)
            PlayerView.switchTargetView(app.player, livePreview, app.video);
        super.onStop();
    }

    private String tr(String ru, String en) { return app.tr(ru, en); }
    private int dp(int value) { return app.dp(value); }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(app);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int slotCount(int width) {
        return width < dp(540) ? 2 : width < dp(800) ? 4 : 6;
    }

    private Button action(LinearLayout parent, String label, Runnable click) {
        Button button = app.compactButton(parent, label, click);
        button.setSingleLine();
        button.setEllipsize(TextUtils.TruncateAt.END);
        return button;
    }

    void refresh() {
        int width = table.getWidth();
        if (width <= 0 || !isShowing()) return;
        View focus = getCurrentFocus();
        boolean restoreFocus = firstLayout || focus == null || focus == scroll || (focus.getTag() instanceof MainActivity.Channel)
                || (focus.getTag() instanceof Epg.Programme);
        firstLayout = false;
        slots = slotCount(width);
        nameWidth = Math.min(dp(180), Math.max(dp(80), width / 4));
        timelineWidth = width - nameWidth;
        description.setVisibility(root.getHeight() < dp(360) ? View.GONE : View.VISIBLE);
        int pages = Math.max(1, (app.displayed.size() + pageSize - 1) / pageSize);
        page = Math.max(0, Math.min(page, pages - 1));
        previousPage.setEnabled(page > 0);
        nextPage.setEnabled(page + 1 < pages);
        counter.setText((page + 1) + " / " + pages);
        dateButton.setText(date.format(new Date(start)));
        dateButton.setContentDescription(tr("Выбрать дату, ", "Select date, ") + dateButton.getText());
        boolean groupHadFocus = focus != null && Boolean.TRUE.equals(focus.getTag());
        header.removeAllViews();
        Button groups = cell(app.group.isEmpty() ? tr("Группы ▾", "Groups ▾") : app.group + " ▾", 0xff303b43);
        groups.setOnClickListener(v -> pickGroup());
        header.addView(groups, new LinearLayout.LayoutParams(nameWidth, dp(40)));
        if (groupHadFocus) groups.requestFocus();
        groups.setTag(Boolean.TRUE);
        for (int i = 0; i < slots; i++) {
            TextView label = new TextView(app);
            label.setText(clock.format(new Date(start + i * SLOT)));
            label.setTextSize(13);
            label.setTextColor(MUTED);
            label.setGravity(Gravity.CENTER_VERTICAL);
            label.setPadding(dp(4), 0, 0, 0);
            header.addView(label, new LinearLayout.LayoutParams(x((i + 1) * SLOT) - x(i * SLOT), -1));
        }

        rows.removeAllViews();
        preferred = null;
        Button first = null, currentChoice = null;
        MainActivity.Channel oldChannel = selectedChannel;
        Epg.Programme oldProgramme = selectedProgramme;
        long now = System.currentTimeMillis();
        nextStateChange = Long.MAX_VALUE;
        for (int i = page * pageSize; i < Math.min(app.displayed.size(), (page + 1) * pageSize); i++) {
            MainActivity.Channel channel = app.displayed.get(i);
            LinearLayout row = new LinearLayout(app);
            int height = dp(app.mobileUi ? 48 : 44);
            rows.addView(row, new LinearLayout.LayoutParams(-1, height));
            row.setTag(channel);
            String label = app.mobileUi ? channel.name : app.channelNumbers.get(channel) + "   " + channel.name;
            Button name = cell(label, channel == app.current ? 0xff294051 : 0xff222b31);
            name.setTag(channel);
            name.setOnFocusChangeListener((v, focused) -> { if (focused) preview(channel, null); });
            name.setOnClickListener(v -> app.channelPage(channel));
            FrameLayout identity = new FrameLayout(app);
            row.addView(identity, new LinearLayout.LayoutParams(nameWidth, height - dp(2)));
            identity.addView(name, new FrameLayout.LayoutParams(-1, -1));
            if (!app.mobileUi && !app.locked(channel) && !channel.logo.isEmpty()) {
                ImageView logo = new ImageView(app);
                logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
                logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                FrameLayout.LayoutParams icon = new FrameLayout.LayoutParams(dp(25), dp(25), Gravity.LEFT | Gravity.CENTER_VERTICAL);
                icon.leftMargin = dp(4);
                identity.addView(logo, icon);
                name.setPadding(dp(33), 0, dp(4), 0);
                app.logos.bind(logo, channel.logo);
            }
            if (first == null) first = name;
            if (channel == app.current) currentChoice = name;
            if (channel == oldChannel) preferred = name;

            FrameLayout timeline = new FrameLayout(app);
            row.addView(timeline, new LinearLayout.LayoutParams(timelineWidth, -1));
            boolean locked = app.locked(channel);
            if (!locked) for (Epg.Programme p : app.epg.forChannel(app.epgId(channel))) {
                if (p.end <= start) continue;
                if (p.start >= start + slots * SLOT) break;
                if (timeline.getChildCount() >= 80) break;
                boolean live = p.start <= now && now < p.end;
                boolean archive = app.canReplay(channel, p, now);
                if (p.start > now) nextStateChange = Math.min(nextStateChange, p.start);
                if (p.end > now) nextStateChange = Math.min(nextStateChange, p.end);
                if (archive) nextStateChange = Math.min(nextStateChange, p.start + channel.replay.days * 86_400_000L + 1);
                Button entry = cell((archive ? "↶  " : "") + p.title, live ? 0xff294051 : p.end <= now ? 0xff192126 : 0xff263037);
                entry.setTag(p);
                entry.setContentDescription(channel.name + ", " + clock.format(new Date(p.start)) + ", " + p.title);
                entry.setOnFocusChangeListener((v, focused) -> { if (focused) preview(channel, p); });
                entry.setOnClickListener(v -> {
                    preview(channel, p);
                    long selectedAt = System.currentTimeMillis();
                    if (!app.mobileUi && p.start <= selectedAt && selectedAt < p.end) {
                        dismiss();
                        app.play(channel);
                        if (app.current == channel && !app.fullscreen) app.toggleFullscreen();
                    } else if (!app.mobileUi && app.canReplay(channel, p, selectedAt)) {
                        app.archive(channel, p);
                        if (app.current == channel && app.isArchive() && !app.fullscreen) app.toggleFullscreen();
                    } else app.programmeDetails(channel, p, this::dismiss);
                });
                entry.setOnLongClickListener(v -> { app.programmeActions(channel, p); return true; });
                int left = x(Math.max(start, p.start) - start);
                int right = x(Math.min(start + slots * SLOT, p.end) - start);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.max(1, right - left - dp(2)), height - dp(2));
                lp.leftMargin = left;
                timeline.addView(entry, lp);
                if (live && (channel == app.current || currentChoice == null)) currentChoice = entry;
                if (channel == oldChannel && oldProgramme != null && p.start == oldProgramme.start) preferred = entry;
            }
            if (timeline.getChildCount() == 0) {
                TextView empty = new TextView(app);
                empty.setText(locked ? tr("Заблокировано", "Locked") : app.guideEmptyText(channel, false));
                empty.setTextColor(MUTED);
                empty.setTextSize(13);
                empty.setGravity(Gravity.CENTER_VERTICAL);
                empty.setPadding(dp(8), 0, 0, 0);
                empty.setMaxLines(2);
                timeline.addView(empty, new FrameLayout.LayoutParams(-1, -1));
            }
        }
        if (preferred == null) preferred = currentChoice != null ? currentChoice : first;
        if (preferred != null) {
            if (preferred.getTag() instanceof MainActivity.Channel) preview((MainActivity.Channel) preferred.getTag(), null);
            else {
                LinearLayout row = (LinearLayout) ((FrameLayout) preferred.getParent()).getParent();
                preview((MainActivity.Channel) row.getTag(), (Epg.Programme) preferred.getTag());
            }
            if (restoreFocus && !app.mobileUi) preferred.requestFocus();
        } else {
            title.setText(tr("Телепрограмма", "TV guide"));
            metadata.setText("");
            description.setText(tr("В этой группе нет каналов", "No channels in this group"));
        }
        updateMarker(now);
        scheduleTick(now);
    }

    private int x(long offset) { return (int) (offset * timelineWidth / (slots * SLOT)); }

    private Button cell(String text, int color) {
        Button button = new Button(app);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(7), 0, dp(5), 0);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setText(text);
        button.setMaxLines(2);
        button.setEllipsize(TextUtils.TruncateAt.END);
        int[] focused = {android.R.attr.state_focused}, pressed = {android.R.attr.state_pressed}, normal = {};
        StateListDrawable background = new StateListDrawable();
        background.addState(pressed, app.channelBackground(0xffc1e5ef, 0));
        background.addState(focused, app.channelBackground(0xffe4edf5, 0));
        background.addState(normal, app.channelBackground(color, 0));
        button.setBackground(background);
        button.setTextColor(new ColorStateList(new int[][]{pressed, focused, normal},
                new int[]{0xff142231, 0xff142231, INK}));
        return button;
    }

    private void preview(MainActivity.Channel ch, Epg.Programme programme) {
        selectedChannel = ch;
        selectedProgramme = programme;
        Epg.Programme p = programme == null && !app.locked(ch) ? app.epg.current(app.epgId(ch)) : programme;
        title.setText(p == null || p.title.isEmpty() ? ch.name : p.title);
        String times = p == null ? "" : "    " + clock.format(new Date(p.start)) + " – " + clock.format(new Date(p.end));
        metadata.setText(ch.name + times);
        description.setText(p == null ? ch.group : p.description);
    }

    private void updateMarker(long now) {
        boolean visible = timelineWidth > 0 && now >= start && now < start + slots * SLOT;
        nowLine.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) nowLine.setTranslationX(nameWidth + x(now - start));
        previousTime.setEnabled(start > now - Epg.WEEK);
        nextTime.setEnabled(start + slots * SLOT < now + Epg.WEEK);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (timelineWidth > 0 && now >= nextStateChange) refresh();
        else {
            updateMarker(now);
            scheduleTick(now);
        }
    }

    private void scheduleTick(long now) {
        handler.removeCallbacks(clockTick);
        long delay = Math.min(60_000L - now % 60_000L, nextStateChange - now);
        handler.postDelayed(clockTick, Math.max(1L, delay));
    }

    private void moveTime(int direction) {
        long now = System.currentTimeMillis();
        long earliest = Math.floorDiv(now - Epg.WEEK, SLOT) * SLOT;
        long latest = Math.floorDiv(now + Epg.WEEK, SLOT) * SLOT;
        start = Math.max(earliest, Math.min(latest, start + direction * slots * SLOT));
        selectedProgramme = null;
        refresh();
    }

    private void goToNow() {
        long now = System.currentTimeMillis();
        start = now - Math.floorMod(now, SLOT) - (slots >= 4 ? SLOT : 0);
        if (app.displayed.contains(app.current)) page = app.displayed.indexOf(app.current) / pageSize;
        selectedChannel = app.current;
        selectedProgramme = app.current == null ? null : app.epg.current(app.epgId(app.current));
        refresh();
    }

    private void changePage(int step) {
        page += step;
        scroll.scrollTo(0, 0);
        refresh();
    }

    private void pickGroup() {
        if (navigation != null) navigation.showGroups();
        else app.groups(this::resetFilteredGrid);
    }

    private void resetFilteredGrid() {
        page = 0;
        selectedChannel = null;
        selectedProgramme = null;
        firstLayout = true;
        scroll.scrollTo(0, 0);
        refresh();
    }

    private boolean pageAtEdge(View focus, int key) {
        if (!(focus.getTag() instanceof MainActivity.Channel) && !(focus.getTag() instanceof Epg.Programme))
            return false;
        if (key != android.view.KeyEvent.KEYCODE_DPAD_UP && key != android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            return false;
        View row = focus;
        while (row.getParent() instanceof View && row.getParent() != rows) row = (View) row.getParent();
        int index = rows.indexOfChild(row);
        int step = key == android.view.KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
        if (step < 0 && (index != 0 || page == 0)) return false;
        if (step > 0 && (index != rows.getChildCount() - 1 || (page + 1) * pageSize >= app.displayed.size()))
            return false;
        long anchor = selectedProgramme == null ? 0 : Math.max(start, selectedProgramme.start);
        page += step;
        int destination = step < 0 ? (page + 1) * pageSize - 1 : page * pageSize;
        selectedChannel = app.displayed.get(destination);
        selectedProgramme = null;
        if (anchor > 0 && !app.locked(selectedChannel))
            for (Epg.Programme p : app.epg.forChannel(app.epgId(selectedChannel))) {
                if (p.start <= anchor && anchor < p.end) { selectedProgramme = p; break; }
            }
        refresh();
        return true;
    }

    private void pickDate() {
        Calendar current = Calendar.getInstance();
        current.setTimeInMillis(start);
        DatePickerDialog picker = new DatePickerDialog(app, (v, y, m, d) -> {
            current.set(y, m, d);
            start = current.getTimeInMillis();
            refresh();
        }, current.get(Calendar.YEAR), current.get(Calendar.MONTH), current.get(Calendar.DAY_OF_MONTH));
        long now = System.currentTimeMillis();
        picker.getDatePicker().setMinDate(now - Epg.WEEK);
        picker.getDatePicker().setMaxDate(now + Epg.WEEK);
        picker.show();
    }
}
