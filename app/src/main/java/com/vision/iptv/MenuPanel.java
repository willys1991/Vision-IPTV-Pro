package com.vision.iptv;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;

/** Shared chrome for navigation, choices, confirmations and input forms. */
final class MenuPanel extends AlertDialog.Builder {
    private final MainActivity app;
    private CharSequence heading;
    private String subtitle = "";
    private String[] icons;
    private String[] details;
    private int selectedRow = ListView.INVALID_POSITION;
    private int selectedTop;
    private boolean navigation;
    private Runnable leftAction;

    MenuPanel navigationSide() { navigation = true; return this; }
    MenuPanel initialRow(int row) { selectedRow = row; return this; }
    MenuPanel onLeft(Runnable action) { leftAction = action; return this; }

    private ColorStateList rowText(int normal) {
        return new ColorStateList(new int[][] {
                {android.R.attr.state_selected}, {android.R.attr.state_pressed}, {}
        }, new int[] {0xff171b1e, 0xff171b1e, normal});
    }

    private void rememberRow(ListView list, int position) {
        selectedRow = position;
        View row = list.getChildAt(position - list.getFirstVisiblePosition());
        selectedTop = row == null ? 0 : row.getTop() - list.getPaddingTop();
    }

    MenuPanel(MainActivity app) {
        super(app, R.style.VisionAlertDialogTheme);
        this.app = app;
    }

    MenuPanel descriptions(String subtitle, String[] icons, String[] details) {
        this.subtitle = subtitle;
        this.icons = icons;
        this.details = details;
        return this;
    }

    @Override public MenuPanel setTitle(CharSequence title) {
        heading = title;
        return this;
    }

    @Override public MenuPanel setItems(CharSequence[] labels, DialogInterface.OnClickListener action) {
        ArrayAdapter<CharSequence> rows = new ArrayAdapter<CharSequence>(
                getContext(), android.R.layout.simple_list_item_1, labels) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, recycled, parent);
                row.setSingleLine(false);
                row.setEllipsize(null);
                row.setTextSize(app.fontSize());
                row.setTextColor(rowText(app.getColor(R.color.vision_menu_text)));
                row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                int vertical = app.dp(app.mobileUi ? 10 : 6);
                row.setPadding(app.dp(20), vertical, app.dp(20), vertical);
                row.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
                row.setMinHeight(app.dp(app.mobileUi ? 50 : 42));
                if (icons != null) {
                    VisionIcons icon = new VisionIcons(icons[position]);
                    icon.setBounds(0, 0, app.dp(22), app.dp(22));
                    row.setCompoundDrawablesRelative(icon, null, null, null);
                    row.setCompoundDrawablePadding(app.dp(14));
                }
                if (details != null && !TextUtils.isEmpty(details[position])) {
                    android.text.SpannableString label = new android.text.SpannableString(
                            labels[position] + "\n" + details[position]);
                    int start = labels[position].length() + 1;
                    label.setSpan(new android.text.style.RelativeSizeSpan(.83f), start, label.length(), 0);
                    label.setSpan(new android.text.style.TextAppearanceSpan(null, 0, -1, rowText(app.getColor(R.color.vision_menu_muted)), null),
                            start, label.length(), 0);
                    row.setText(label);
                }
                return row;
            }
        };
        super.setAdapter(rows, (dialog, position) -> {
            // A child opened by this row can return to the same parent and selection.
            rememberRow(((AlertDialog) dialog).getListView(), position);
            AlertDialog previous = app.openingMenu;
            app.openingMenu = (AlertDialog) dialog;
            try {
                if (action != null) action.onClick(dialog, position);
            } finally {
                app.openingMenu = previous;
            }
        });
        return this;
    }

    @Override public MenuPanel setView(View view) {
        if (view instanceof LinearLayout) {
            ScrollView scroll = new ScrollView(getContext());
            scroll.addView(view);
            view = scroll;
        }
        super.setView(view);
        return this;
    }

    @Override public AlertDialog create() {
        AlertDialog parent = app.openingMenu;
        LinearLayout header = new LinearLayout(getContext());
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(app.dp(8), app.dp(6), app.dp(16), app.dp(6));
        header.setBackgroundColor(app.getColor(R.color.vision_menu_header));
        Button back = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
        back.setText("‹");
        back.setTextSize(26);
        back.setContentDescription(app.tr("Назад", "Back"));
        back.setPadding(0, 0, 0, 0);
        header.addView(back, new LinearLayout.LayoutParams(app.dp(48), app.dp(48)));
        if (!app.mobileUi) {
            back.setVisibility(View.GONE);
            header.setPadding(app.dp(20), app.dp(18), app.dp(16), app.dp(12));
        }
        LinearLayout captions = new LinearLayout(getContext());
        captions.setOrientation(LinearLayout.VERTICAL);
        header.addView(captions, new LinearLayout.LayoutParams(0, -2, 1));
        TextView title = app.infoText(captions, 19, app.getColor(R.color.vision_menu_text));
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setMaxLines(3);
        title.setText(heading == null ? "Vision IPTV Pro" : heading);
        if (!subtitle.isEmpty()) app.infoText(captions, 13, app.getColor(R.color.vision_menu_muted)).setText(subtitle);
        super.setCustomTitle(header);
        AlertDialog dialog = super.create();
        back.setOnClickListener(v -> dialog.cancel());
        if (parent != null) dialog.setOnCancelListener(d -> {
            if (!app.isFinishing() && !app.isDestroyed() && !parent.isShowing()) parent.show();
        });
        dialog.setOnShowListener(d -> {
            attach(app, dialog);
            if (navigation && dialog.getWindow() != null) dialog.getWindow().setGravity(Gravity.START | Gravity.TOP);
            ListView list = dialog.getListView();
            if (list != null) {
                list.setDivider(null);
                list.setSelector(app.channelBackground(app.getColor(R.color.vision_menu_focus), 0));
                list.setDrawSelectorOnTop(false);
                if (list.getChoiceMode() != ListView.CHOICE_MODE_NONE) {
                    for (int i = 0; i < list.getChildCount(); i++) styleChoice(list.getChildAt(i));
                    list.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                        @Override public void onChildViewAdded(View group, View child) { styleChoice(child); }
                        @Override public void onChildViewRemoved(View group, View child) { }
                    });
                }
                if (!app.mobileUi) {
                    list.requestFocus();
                    if (selectedRow >= 0 && selectedRow < list.getCount())
                        list.setSelectionFromTop(selectedRow, selectedTop);
                }
                if (leftAction != null) list.setOnKeyListener((v, key, event) -> {
                    if (key != KeyEvent.KEYCODE_DPAD_LEFT) return false;
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                        rememberRow(list, list.getSelectedItemPosition());
                        AlertDialog previous = app.openingMenu;
                        app.openingMenu = dialog;
                        try { leftAction.run(); } finally { app.openingMenu = previous; }
                        dialog.dismiss();
                    }
                    return true;
                });
            }
        });
        return dialog;
    }

    private void styleChoice(View child) {
        TextView label = child.findViewById(android.R.id.text1);
        if (label == null) return;
        label.setTextSize(app.fontSize());
        label.setSingleLine(false);
        label.setMinHeight(app.dp(50));
        label.setPaddingRelative(app.dp(20), app.dp(8), app.dp(20), app.dp(8));
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        if (lp != null && lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            child.setLayoutParams(lp);
        }
    }

    static void attach(MainActivity app, Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setGravity(Gravity.END | Gravity.TOP);
        window.setBackgroundDrawable(new ColorDrawable(app.menuSurfaceColor()));
        window.setDimAmount(.50f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Runnable resize = () -> {
            int available = app.layoutRoot.getWidth();
            if (available == 0) available = app.getResources().getDisplayMetrics().widthPixels;
            int width = available < app.dp(540) ? available - app.dp(16)
                    : Math.min(available, Math.min(app.dp(480), Math.max(app.dp(320), available * 38 / 100)));
            window.setLayout(Math.max(1, width), ViewGroup.LayoutParams.MATCH_PARENT);
        };
        resize.run();
        View.OnLayoutChangeListener listener = (v, l, t, r, b, ol, ot, or, ob) -> {
            if (r-l != or-ol) resize.run();
        };
        app.layoutRoot.addOnLayoutChangeListener(listener);
        window.getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { }
            @Override public void onViewDetachedFromWindow(View view) {
                app.layoutRoot.removeOnLayoutChangeListener(listener);
                view.removeOnAttachStateChangeListener(this);
            }
        });
    }
}
