package tv.vela.launcher;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A bounded row of native app shortcuts shared by the HDMI Home in both editions. */
final class VelaStartApps extends LinearLayout {
    private static final int MAX_SHORTCUTS = 5;

    static List<LiteCatalog.App> read(Context context) {
        List<LiteCatalog.App> apps = LiteCatalog.apps(context);
        java.util.Set<String> hidden=VelaLayout.hiddenApps(context);
        apps.removeIf(app->hidden.contains(app.key));
        List<String> order = VelaLayout.apps(context);
        Map<String, Integer> rank = new HashMap<>();
        for (int i = 0; i < order.size(); i++) rank.put(order.get(i), i);
        apps.sort(Comparator.comparingInt(app -> rank.getOrDefault(app.key, Integer.MAX_VALUE)));
        return new ArrayList<>(apps.subList(0, Math.min(MAX_SHORTCUTS, apps.size())));
    }

    VelaStartApps(Context context, List<LiteCatalog.App> apps, Runnable showApps) {
        super(context);
        setOrientation(HORIZONTAL);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        setWeightSum(MAX_SHORTCUTS);
        addShortcut(L10n.text("All apps"), null, showApps);
        update(apps);
    }

    void update(List<LiteCatalog.App> apps) {
        android.view.View focus = findFocus();
        Object selected = focus == null ? null : focus.getTag();
        if (getChildCount() > 1) removeViews(1, getChildCount() - 1);
        Context context = getContext();
        for (LiteCatalog.App app : apps) addShortcut(app.title, app, () -> {
            try {
                context.startActivity(app.intent());
            } catch (RuntimeException unavailable) {
                Toast.makeText(context, L10n.text("App unavailable"), Toast.LENGTH_SHORT).show();
            }
        });
        if (selected != null) {
            android.view.View restored = findViewWithTag(selected);
            (restored == null ? getChildAt(0) : restored).requestFocus();
        }
    }

    private void addShortcut(String title, LiteCatalog.App app, Runnable open) {
        TextView button = new TextView(getContext());
        button.setText(title);
        VelaReading.textSize(button,20);
        button.setTypeface(Ui.medium);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setSingleLine();
        button.setHorizontallyScrolling(false);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(16, 0, 14, 0);
        button.setFocusable(true);
        button.setFocusableInTouchMode(true);
        button.setDefaultFocusHighlightEnabled(false);
        Drawable grid = app == null ? getContext().getDrawable(R.drawable.nav_apps).mutate() : null;
        if (grid != null) {
            grid.setBounds(0, 0, 26, 26);
            grid.setTint(VelaTheme.WHITE);
            button.setCompoundDrawablePadding(12);
            button.setCompoundDrawablesRelative(grid, null, null, null);
        }
        if (app != null) {
            button.setTag(app.key);
            try {
                Drawable icon = getContext().getPackageManager().getActivityIcon(app.component);
                icon.setBounds(0, 0, 38, 38);
                button.setCompoundDrawablePadding(12);
                button.setCompoundDrawablesRelative(icon, null, null, null);
            } catch (android.content.pm.PackageManager.NameNotFoundException unavailable) {
                // A package may disappear while this row is being created.
            }
        }
        int accent = VelaReading.accent(getContext());
        button.setTextColor(VelaTheme.WHITE);
        button.setBackground(VelaTheme.row(false, accent));
        button.setOnFocusChangeListener((view, focused) -> {
            if (grid != null) grid.setTint(focused ? VelaTheme.INK : VelaTheme.WHITE);
            button.setTextColor(focused ? VelaTheme.INK : VelaTheme.WHITE);
            button.setBackground(VelaTheme.row(focused, accent));
        });
        button.setOnClickListener(view -> open.run());
        // Let TextView lay out its label and relative drawable together, once direction is resolved.
        if (grid != null) button.setMinWidth(198);
        LayoutParams params = app == null
                ? new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
                : new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
        params.rightMargin = 14;
        addView(button, params);
    }
}
