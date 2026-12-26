package cn.qingswipe.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final String DETAILS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS";
    private static final String HIGHLIGHT_KEY = ":settings:fragment_args_key";
    private final Runnable refresh = this::render;
    private Dialog guide;
    private android.content.SharedPreferences prefs;
    private boolean video;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        cn.androidapps.update.Updates.add(this, findViewById(R.id.content),0xff006553);
        int maxWidth = getResources().getInteger(R.integer.max_content_width);
        if (getResources().getConfiguration().screenWidthDp > maxWidth) {
            findViewById(R.id.content).getLayoutParams().width =
                    Math.round(maxWidth * getResources().getDisplayMetrics().density);
        }
        findViewById(R.id.preview).setClipToOutline(true);
        findViewById(R.id.accessibility).setClipToOutline(true);
        prefs = getSharedPreferences("controls", MODE_PRIVATE);
        video = prefs.getBoolean("video", false);
        android.widget.RadioGroup modes = findViewById(R.id.modes);
        modes.check(video ? R.id.video : R.id.timed);
        modes.setOnCheckedChangeListener((group, id) -> {
            video = id == R.id.video;
            prefs.edit().putBoolean("video", video).apply();
            render();
        });
        findViewById(R.id.accessibility).setOnClickListener(v -> {
            SwipeService service = SwipeService.connected();
            if (service == null) explainPermission();
            else {
                service.stopSwiping();
                openSettings(serviceDetails());
            }
        });
        findViewById(R.id.toggle).setOnClickListener(v -> {
            SwipeService service = SwipeService.connected();
            if (service != null && service.isRunning()) service.stopSwiping();
            else if (service == null) explainPermission();
            else if (video && !prefs.getBoolean("screenNotice", false)) {
                new android.app.AlertDialog.Builder(this).setTitle(R.string.video)
                        .setMessage(R.string.video_notice)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.video_confirm, (d, which) -> {
                            prefs.edit().putBoolean("screenNotice", true).apply();
                            begin();
                        }).show();
            } else begin();
        });
        if (savedInstanceState != null && savedInstanceState.getBoolean("showGuide")
                && SwipeService.connected() == null) {
            explainPermission();
        }
    }

    private void begin() {
        SwipeService service = SwipeService.connected();
        if (service == null) { explainPermission(); return; }
        if (service.startSwiping(video)) moveTaskToBack(true);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("showGuide", guide != null && guide.isShowing());
    }

    @Override protected void onDestroy() {
        if (guide != null) guide.dismiss();
        super.onDestroy();
    }

    @Override protected void onStart() {
        super.onStart();
        SwipeService.stateListener = refresh;
        render();
    }

    @Override protected void onStop() {
        if (SwipeService.stateListener == refresh) SwipeService.stateListener = null;
        super.onStop();
    }

    private void render() {
        SwipeService service = SwipeService.connected();
        boolean running = service != null && service.isRunning();
        TextView status = findViewById(R.id.status);
        status.setText(!running ? R.string.idle : service.paused() ? R.string.paused :
                video ? R.string.watching : R.string.running);
        findViewById(R.id.video).setEnabled(!running);
        findViewById(R.id.timed).setEnabled(!running);
        TextView frequency = findViewById(R.id.frequency);
        frequency.setText(video ? getString(R.string.video_frequency)
                : getString(R.string.frequency, SwipeService.INTERVAL_SECONDS));
        status.setCompoundDrawableTintList(ColorStateList.valueOf(
                getColor(running ? R.color.accent : R.color.muted)));
        TextView permission = findViewById(R.id.permission_state);
        permission.setText(service == null ? R.string.enable : R.string.enabled);
        View toggle = findViewById(R.id.toggle);
        toggle.setBackgroundTintList(ColorStateList.valueOf(
                getColor(running ? R.color.stop : R.color.accent)));
        TextView label = findViewById(R.id.toggle_label);
        label.setText(running ? R.string.stop : R.string.start);
        ImageView icon = findViewById(R.id.toggle_icon);
        icon.setImageResource(running ? R.drawable.ic_stop : R.drawable.ic_play);
        TextView instructions = findViewById(R.id.instructions);
        instructions.setText(running ? getString(R.string.active_instructions)
                : video ? getString(R.string.video_instructions)
                : getString(R.string.instructions, SwipeService.COUNTDOWN_SECONDS));
    }

    private void explainPermission() {
        if (guide != null && guide.isShowing()) return;
        Intent details = serviceDetails();
        guide = new Dialog(this);
        guide.requestWindowFeature(Window.FEATURE_NO_TITLE);
        guide.setContentView(R.layout.permission_guide);
        guide.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        TextView findService = guide.findViewById(R.id.find_service);
        if (details != null) {
            findService.setVisibility(View.GONE);
        } else if (usesRedMagicServiceKey()) {
            findService.setText(R.string.find_service_redmagic);
        }
        guide.findViewById(R.id.cancel).setOnClickListener(v -> guide.dismiss());
        guide.findViewById(R.id.open_settings).setOnClickListener(v -> {
            guide.dismiss();
            openSettings(details);
        });
        guide.show();
        int width = Math.min(getResources().getConfiguration().screenWidthDp - 40, 420);
        guide.getWindow().setLayout(Math.round(width * getResources().getDisplayMetrics().density),
                WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private String serviceKey() {
        return new ComponentName(this, SwipeService.class).flattenToString();
    }

    private static boolean usesRedMagicServiceKey() {
        // RedMagicOS 11.5 on the NX809J prefixes accessibility list keys only.
        return "REDMAGIC".equalsIgnoreCase(Build.BRAND) && "NX809J".equalsIgnoreCase(Build.DEVICE);
    }

    private Intent serviceDetails() {
        // Stock Android reserves this screen for privileged callers. Some OEMs expose it.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;
        Intent details = new Intent(DETAILS).putExtra(Intent.EXTRA_COMPONENT_NAME, serviceKey());
        ResolveInfo match = getPackageManager().resolveActivity(details,
                PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
        if (match == null) return null;
        ActivityInfo info = match.activityInfo;
        if (!info.exported || (info.permission != null
                && checkSelfPermission(info.permission) != PackageManager.PERMISSION_GRANTED)) {
            return null;
        }
        return details.setClassName(info.packageName, info.name);
    }

    private void openSettings(Intent details) {
        if (details != null) {
            try {
                startActivity(details);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // Fall back if the system declines the direct launch.
            }
        }
        // Settings versions read the highlight key from the intent or fragment arguments.
        String key = usesRedMagicServiceKey() ? "app_data_usage_" + serviceKey() : serviceKey();
        Bundle args = new Bundle();
        args.putString(HIGHLIGHT_KEY, key);
        Intent list = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(HIGHLIGHT_KEY, key)
                .putExtra(":settings:show_fragment_args", args);
        try {
            startActivity(list);
            // This Settings build scrolls to the service but does not tint its row.
            if (usesRedMagicServiceKey() && SwipeService.connected() == null) {
                Toast.makeText(this, R.string.settings_hint, Toast.LENGTH_SHORT).show();
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_LONG).show();
        }
    }
}
