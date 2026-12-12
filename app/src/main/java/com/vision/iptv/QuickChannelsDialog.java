package com.vision.iptv;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

/** A remote-friendly channel picker over the existing video surface. */
final class QuickChannelsDialog extends Dialog {
    private final MainActivity app;
    private final ListView rows;
    private final Button groups;

    QuickChannelsDialog(MainActivity app) {
        super(app);
        this.app = app;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        app.applyDialogMotion(this);
        LinearLayout panel = new LinearLayout(app);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(app.dp(10), app.dp(12), app.dp(10), app.dp(8));
        panel.setBackgroundColor(app.overlayColor(app.getColor(R.color.vision_menu_surface), "sidebarOpacity", 85));
        LinearLayout header = new LinearLayout(app);
        panel.addView(header);
        groups = app.compactButton(header, app.tr("Группы", "Groups"), this::pickGroup);
        rows = new ListView(app);
        rows.setDivider(null);
        rows.setSelector(new ColorDrawable(Color.TRANSPARENT));
        panel.addView(rows, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView empty = app.infoText(panel, 15, app.getColor(R.color.vision_menu_text));
        empty.setText(app.tr("В этой группе нет каналов", "No channels in this group"));
        rows.setEmptyView(empty);
        rows.setOnItemClickListener((parent, view, position, id) -> {
            MainActivity.Channel channel = (MainActivity.Channel) parent.getItemAtPosition(position);
            if (channel != null) {
                dismiss();
                app.play(channel);
            }
        });
        rows.setOnKeyListener((view, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (key == KeyEvent.KEYCODE_DPAD_LEFT) pickGroup();
                else {
                    MainActivity.Channel channel = (MainActivity.Channel) rows.getSelectedItem();
                    if (channel != null) {
                        dismiss();
                        app.channelPage(channel);
                    }
                }
            }
            return true;
        });
        setContentView(panel);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_MENU) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                dismiss();
                app.remoteAction(0);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void pickGroup() {
        app.groups(this::focusChannels);
    }

    private void focusChannels() {
        groups.setText(app.onlyFav ? app.tr("Избранное", "Favorites")
                : app.group.isEmpty() ? app.tr("Все каналы", "All channels") : app.group);
        if (app.displayed.isEmpty()) groups.requestFocus();
        else {
            rows.requestFocus();
            rows.setSelection(Math.max(0, app.displayed.indexOf(app.current)));
        }
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (isShowing() && app.activityVisible) app.refreshChannelRows();
            rows.postDelayed(this, 30000);
        }
    };

    @Override protected void onStart() {
        super.onStart();
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        window.setDimAmount(0f);
        window.getDecorView().setSystemUiVisibility(app.getWindow().getDecorView().getSystemUiVisibility());
        int width = Math.min(app.getResources().getConfiguration().screenWidthDp / 2, app.sidebarWidth());
        window.setLayout(app.dp(width), -1);
        rows.setAdapter(app.channelAdapter);
        focusChannels();
        rows.postDelayed(refresh, 30000);
    }

    @Override protected void onStop() {
        rows.removeCallbacks(refresh);
        rows.setAdapter(null);
        super.onStop();
    }
}
