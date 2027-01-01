package app.template.extension.win;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/**
 * Runtime side of WIN's "Mben patches" settings section.
 *
 * - AMOLED: the app has no dark theme, so the toggle switches AppCompat to night mode and the
 *   patched themes allow HWUI force-dark, which inverts the light UI (white becomes #000000) for
 *   both Views and Compose.
 * - System font: every resource font (Views via ResourcesCompat, Compose via Resources.getFont)
 *   is swapped for the system sans-serif at the weight its resource name implies.
 *
 * Both are read once per process, so toggling restarts the app.
 */
public final class WinPatches {

    private static final String PREFS = "mben_patches";
    private static final String KEY_AMOLED = "amoled";
    private static final String KEY_SYSTEM_FONT = "system_font";
    private static final String SECTION_TAG = "mben_patches_section";

    private static final int MODE_NIGHT_YES = 2;

    private static SharedPreferences prefs;

    private WinPatches() {
    }

    /** The app's Context; replaces FacebookSdk.getApplicationContext() once the SDK is removed. */
    public static Context context() {
        try {
            return (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isOn(String key) {
        if (prefs == null) {
            Context app = context();
            if (app == null) return false;
            prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }
        return prefs.getBoolean(key, KEY_AMOLED.equals(key)); // AMOLED is on until switched off
    }

    /** Wraps every AppCompatDelegate.setDefaultNightMode argument. */
    public static int nightMode(int original) {
        return isOn(KEY_AMOLED) ? MODE_NIGHT_YES : original;
    }

    /** System replacement for resource font [id], or null to load the app's own font. */
    public static Typeface systemFont(Resources resources, int id) {
        if (!isOn(KEY_SYSTEM_FONT)) return null;
        String name;
        try {
            name = resources.getResourceEntryName(id).toLowerCase(Locale.ROOT);
        } catch (Resources.NotFoundException e) {
            return null;
        }
        Typeface family = name.startsWith("mono") ? Typeface.MONOSPACE : Typeface.SANS_SERIF;
        boolean italic = name.contains("italic");
        int weight = weightOf(name);
        if (Build.VERSION.SDK_INT >= 28) return Typeface.create(family, weight, italic);
        return Typeface.create(family, (weight >= 600 ? Typeface.BOLD : Typeface.NORMAL) | (italic ? Typeface.ITALIC : 0));
    }

    static int weightOf(String name) {
        if (name.contains("semibold")) return 600; // before "bold"
        if (name.contains("bold")) return 700;
        if (name.contains("medium")) return 500;
        if (name.contains("light")) return 300;
        if (name.contains("thin")) return 100;
        return 400;
    }

    /** Replaces Compose's Resources.getFont(id) call (only reached on API 26+). */
    @android.annotation.TargetApi(26)
    public static Typeface fontOr(Resources resources, int id) {
        Typeface system = systemFont(resources, id);
        return system != null ? system : resources.getFont(id);
    }

    /** Called at the end of SettingsActivity.onCreate; fills the placeholder the layout patch adds. */
    public static void addSettingsSection(Activity activity) {
        View root = activity.findViewById(android.R.id.content);
        ViewGroup section = root == null ? null : root.findViewWithTag(SECTION_TAG);
        if (section == null || section.getChildCount() > 0) return;

        Resources res = activity.getResources();
        String pkg = activity.getPackageName();
        TextView titleStyle = root.findViewById(res.getIdentifier("settingsCacheTitle", "id", pkg));
        TextView summaryStyle = root.findViewById(res.getIdentifier("settingsCacheSubTitle", "id", pkg));

        View separator = new View(activity);
        int separatorColor = res.getIdentifier("colorLightGray", "color", pkg);
        separator.setBackgroundColor(separatorColor != 0 ? activity.getColor(separatorColor) : 0xFFE0E0E0);
        section.addView(separator, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 2)));

        TextView title = text(activity, "Mben patches", titleStyle);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.setMargins(dp(activity, 16), dp(activity, 16), dp(activity, 16), dp(activity, 8));
        section.addView(title, titleLp);

        section.addView(row(activity, "Enable AMOLED black theme",
                "Pure black dark mode. Restarts the app.", KEY_AMOLED, titleStyle, summaryStyle));
        section.addView(row(activity, "Use system font",
                "Replace the app fonts with the system font. Restarts the app.", KEY_SYSTEM_FONT, titleStyle, summaryStyle));
    }

    private static View row(Activity activity, String label, String summary, String key,
                            TextView titleStyle, TextView summaryStyle) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 8));

        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView labelView = text(activity, label, summaryStyle);
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        if (titleStyle != null) labelView.setTextColor(titleStyle.getCurrentTextColor());
        texts.addView(labelView);
        texts.addView(text(activity, summary, summaryStyle));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch toggle = new Switch(activity);
        toggle.setChecked(isOn(key));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(key, checked).commit(); // commit: the process is killed next
            restart(activity);
        });
        row.addView(toggle);
        row.setOnClickListener(v -> toggle.toggle());
        return row;
    }

    private static TextView text(Context context, String value, TextView style) {
        TextView view = new TextView(context);
        view.setText(value);
        if (style != null) {
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, style.getTextSize());
            view.setTypeface(style.getTypeface());
            view.setTextColor(style.getTextColors());
        }
        return view;
    }

    private static void restart(Activity activity) {
        Intent launch = activity.getPackageManager().getLaunchIntentForPackage(activity.getPackageName());
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            activity.startActivity(launch);
        }
        Runtime.getRuntime().exit(0);
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
