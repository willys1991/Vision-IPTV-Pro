package com.vision.iptv;

import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** The TV drawers share the guide window, so the grid and live preview stay in place. */
final class GuideNavigation {
    private final MainActivity app;
    private final LinearLayout guide, strip;
    private final ListView groups;
    private final LinearLayout rail;
    private final TextView brand;
    private final Button[] items = new Button[6];
    private final int compactWidth, expandedWidth;
    private boolean expanded;
    private final Runnable groupChanged;
    private View gridFocus;

    GuideNavigation(MainActivity app, FrameLayout host, LinearLayout guide, Runnable groupChanged) {
        this.app = app;
        this.guide = guide;
        this.groupChanged = groupChanged;
        strip = new LinearLayout(app);
        strip.setBackgroundColor(app.getColor(R.color.vision_menu_surface));
        host.addView(strip, new FrameLayout.LayoutParams(-2, -1, Gravity.LEFT));
        int width = app.getResources().getDisplayMetrics().widthPixels;
        compactWidth = Math.max(app.dp(40), width * 6 / 100);
        expandedWidth = width * 23 / 100;
        rail = new LinearLayout(app);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setBackgroundColor(0xff24272a);
        strip.addView(rail, new LinearLayout.LayoutParams(compactWidth, -1));
        brand = app.infoText(rail, 22, 0xff70bcf4);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setPadding(app.dp(9), app.dp(7), 0, 0);
        rail.addView(new View(app), new LinearLayout.LayoutParams(1, 0, 1));
        addAction(0, "search", app.tr("Поиск", "Search"), this::search);
        addAction(1, "tv", app.tr("ТВ", "TV"), this::showGroups);
        addAction(2, "record", app.tr("Записи", "Recordings"), app::recordMenu);
        addAction(3, "list", app.tr("Мой список", "My list"), () -> ProgrammeList.open(app));
        addAction(4, "grid", app.tr("Ещё", "More"), app::mainMenu);
        rail.addView(new View(app), new LinearLayout.LayoutParams(1, 0, 1));
        addAction(5, "settings", app.tr("Настройки", "Settings"), app::settingsMenu);
        groups = list(width * 27 / 100);
        groups.setBackgroundColor(0xff16191b);
        groups.setOnItemClickListener((parent, view, pos, id) -> {
            app.onlyFav = pos == 0;
            app.onlyUhd = false;
            app.filter = "";
            app.group = pos < 2 ? "" : (String) groups.getItemAtPosition(pos);
            applyFilter();
        });
        strip.setVisibility(View.GONE);
    }

    private void addAction(int i, String glyph, String label, Runnable click) {
        Button item = new Button(app);
        items[i] = item;
        item.setContentDescription(label);
        item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        item.setSingleLine();
        item.setAllCaps(false);
        item.setMinWidth(0);
        item.setMinimumWidth(0);
        item.setTextSize(15);
        item.setPadding(app.dp(8), 0, app.dp(4), 0);
        app.styleTvButton(item);
        VisionIcons icon = new VisionIcons(glyph);
        icon.setBounds(0, 0, app.dp(18), app.dp(18));
        item.setCompoundDrawablesRelative(icon, null, null, null);
        item.setCompoundDrawablePadding(app.dp(12));
        item.setOnClickListener(v -> { if (expanded) click.run(); else showMenu(); });
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, app.dp(40));
        size.setMargins(app.dp(5), app.dp(1), app.dp(5), app.dp(1));
        rail.addView(item, size);
    }

    private void search() {
        EditText input = new EditText(app);
        input.setSingleLine(true);
        input.setText(app.filter);
        new MenuPanel(app).setTitle(app.tr("Поиск", "Search")).setView(input)
                .setPositiveButton(app.tr("Найти", "Search"), (d,w) -> {
                    app.filter = input.getText().toString().trim();
                    app.onlyFav = false;
                    app.onlyUhd = false;
                    app.group = "";
                    applyFilter();
                }).setNegativeButton(app.tr("Отмена", "Cancel"), null).show();
    }

    private void sizeRail(boolean open) {
        expanded = open;
        int width = open ? expandedWidth : compactWidth;
        rail.setLayoutParams(new LinearLayout.LayoutParams(width, -1));
        brand.setText(open ? "Vision IPTV" : "V");
        for (Button item : items) {
            item.setText(open ? item.getContentDescription() : "");
            item.setFocusable(open);
        }
        groups.setFocusable(!open);
        guide.setTranslationX(groups.getLayoutParams().width + width);
    }

    private ListView list(int width) {
        ListView list = new ListView(app);
        list.setDivider(null);
        list.setPadding(app.dp(6), app.dp(12), app.dp(6), app.dp(12));
        list.setSelector(app.channelBackground(app.getColor(R.color.vision_menu_focus), 0));
        strip.addView(list, new LinearLayout.LayoutParams(width, -1));
        return list;
    }

    private void populate(ListView list, List<String> labels) {
        list.setAdapter(new ArrayAdapter<String>(app, android.R.layout.simple_list_item_1, labels) {
            @Override public View getView(int pos, View recycled, ViewGroup parent) {
                TextView text = (TextView) super.getView(pos, recycled, parent);
                text.setTextSize(15);
                text.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_selected}, {}},
                        new int[]{0xff171b1e, 0xffeff2f4}));
                text.setSingleLine();
                text.setEllipsize(android.text.TextUtils.TruncateAt.END);
                text.setGravity(Gravity.CENTER_VERTICAL);
                text.setLayoutParams(new AbsListView.LayoutParams(-1, app.dp(42)));
                return text;
            }
        });
    }

    void showGroups() {
        if (!isOpen()) gridFocus = guide.findFocus();
        TreeSet<String> names = new TreeSet<>();
        for (MainActivity.Channel ch : app.channels)
            if (!app.hidden(ch) && !ch.group.isEmpty()) names.add(ch.group);
        ArrayList<String> labels = new ArrayList<>();
        labels.add(app.tr("Избранное", "Favorites"));
        labels.add(app.tr("Все каналы", "All channels"));
        labels.addAll(names);
        int top = Math.min(guide.getHeight() / 3, Math.max(0, guide.getHeight() - app.dp(168)));
        groups.setPadding(app.dp(8), top, app.dp(8), app.dp(6));
        populate(groups, labels);
        sizeRail(false);
        strip.setVisibility(View.VISIBLE);
        guide.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        groups.requestFocus();
        groups.setSelection(app.onlyFav ? 0 : app.group.isEmpty() ? 1 : Math.max(1, labels.lastIndexOf(app.group)));
    }

    private void showMenu() {
        sizeRail(true);
        items[1].requestFocus();
    }

    private void applyFilter() {
        app.render();
        close();
        groupChanged.run();
    }

    private void close() {
        strip.setVisibility(View.GONE);
        guide.setTranslationX(0);
        guide.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (gridFocus != null && gridFocus.isAttachedToWindow()) gridFocus.requestFocus();
        else guide.requestFocus();
        gridFocus = null;
    }

    boolean isOpen() { return strip.getVisibility() == View.VISIBLE; }

    boolean handle(KeyEvent event) {
        if (!isOpen()) return false;
        int key = event.getKeyCode();
        if (key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT && key != KeyEvent.KEYCODE_BACK)
            return false;
        // Handle Back on release so closing a drawer cannot also dismiss the dialog.
        if (key == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_DOWN) return true;
        if ((key == KeyEvent.KEYCODE_BACK && !event.isCanceled())
                || (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)) {
            if (key == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (!expanded) showMenu();
            } else if (expanded) showGroups();
            else close();
        }
        return true;
    }
}
