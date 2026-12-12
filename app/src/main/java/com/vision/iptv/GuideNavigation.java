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
    private final ListView groups, menu;
    private final Runnable groupChanged;
    private View gridFocus;

    GuideNavigation(MainActivity app, FrameLayout host, LinearLayout guide, Runnable groupChanged) {
        this.app = app;
        this.guide = guide;
        this.groupChanged = groupChanged;
        strip = new LinearLayout(app);
        strip.setBackgroundColor(app.getColor(R.color.vision_menu_surface));
        host.addView(strip, new FrameLayout.LayoutParams(-2, -1, Gravity.LEFT));
        int width = Math.min(app.dp(224), app.getResources().getDisplayMetrics().widthPixels / 4);
        menu = list(width);
        groups = list(width);
        String[] actions = {app.tr("Поиск", "Search"), app.tr("ТВ", "TV"), app.tr("Записи", "Recordings"),
                app.tr("Мой список", "My list"), app.tr("Настройки", "Settings"), app.tr("Ещё", "More")};
        populate(menu, java.util.Arrays.asList(actions));
        menu.setOnItemClickListener((parent, view, pos, id) -> {
            switch (pos) {
                case 0:
                    EditText input = new EditText(app);
                    input.setSingleLine(true);
                    input.setText(app.filter);
                    new MenuPanel(app).setTitle(actions[0]).setView(input)
                            .setPositiveButton(app.tr("Найти", "Search"), (d,w) -> {
                                app.filter = input.getText().toString().trim();
                                app.onlyFav = false;
                                app.onlyUhd = false;
                                app.group = "";
                                applyFilter();
                            }).setNegativeButton(app.tr("Отмена", "Cancel"), null).show();
                    break;
                case 1: showGroups(); break;
                case 2: app.recordMenu(); break;
                case 3: ProgrammeList.open(app); break;
                case 4: app.settingsMenu(); break;
                case 5: app.mainMenu(); break;
            }
        });
        groups.setOnItemClickListener((parent, view, pos, id) -> {
            app.onlyFav = pos == 0;
            app.onlyUhd = false;
            app.filter = "";
            app.group = pos < 2 ? "" : (String) groups.getItemAtPosition(pos);
            applyFilter();
        });
        strip.setVisibility(View.GONE);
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
        populate(groups, labels);
        menu.setVisibility(View.GONE);
        strip.setVisibility(View.VISIBLE);
        guide.setTranslationX(groups.getLayoutParams().width);
        guide.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        groups.requestFocus();
        groups.setSelection(app.onlyFav ? 0 : app.group.isEmpty() ? 1 : Math.max(1, labels.lastIndexOf(app.group)));
    }

    private void showMenu() {
        menu.setVisibility(View.VISIBLE);
        guide.setTranslationX(groups.getLayoutParams().width + menu.getLayoutParams().width);
        menu.requestFocus();
        menu.setSelection(1);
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
                if (menu.getVisibility() != View.VISIBLE) showMenu();
            } else if (menu.getVisibility() == View.VISIBLE) showGroups();
            else close();
        }
        return true;
    }
}
