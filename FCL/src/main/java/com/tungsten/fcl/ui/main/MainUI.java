package com.tungsten.fcl.ui.main;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mio.util.AndroidUtilKt;
import com.tungsten.fcl.R;
import com.tungsten.fcl.activity.MainActivity;
import com.tungsten.fclcore.task.Schedulers;
import com.tungsten.fclcore.task.Task;
import com.tungsten.fclcore.util.Logging;
import com.tungsten.fclcore.util.io.HttpRequest;
import com.tungsten.fcllibrary.component.ui.FCLCommonUI;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.logging.Level;

public class MainUI extends FCLCommonUI {

    public static final String GITHUB_URL = "https://github.com/DarkXofiz/NovarLauncher";

    private static final String NEWS_URL = "https://www.minecraft.net/articles";
    private static final String VERSION_MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

    public MainUI(Context context, int id) {
        super(context, id);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        findViewById(R.id.play).setOnClickListener(v -> MainActivity.getInstance().launchSelected());
        findViewById(R.id.play_more).setOnClickListener(v -> MainActivity.getInstance().showPlayMenu(v));
        findViewById(R.id.quick_mods).setOnClickListener(v -> MainActivity.getInstance().openQuickMods());
        findViewById(R.id.quick_packs).setOnClickListener(v -> MainActivity.getInstance().openQuickPacks());
        findViewById(R.id.quick_settings).setOnClickListener(v -> MainActivity.getInstance().openQuickSettings());
        findViewById(R.id.quick_files).setOnClickListener(v -> MainActivity.getInstance().openQuickFiles());
        View.OnClickListener openNews = v -> AndroidUtilKt.openLink(getContext(), NEWS_URL);
        findViewById(R.id.news_all).setOnClickListener(openNews);
        findViewById(R.id.news_item).setOnClickListener(openNews);
        loadLatestRelease();
    }

    /** Duyuru kartını Mojang'ın son kararlı sürümüyle günceller; internet yoksa varsayılan metin kalır. */
    private void loadLatestRelease() {
        TextView title = findViewById(R.id.news_title);
        TextView date = findViewById(R.id.news_date);
        Task.supplyAsync(() -> {
                    JsonObject manifest = HttpRequest.HttpGetRequest.GET(VERSION_MANIFEST_URL).getJson(JsonObject.class);
                    String latest = manifest.getAsJsonObject("latest").get("release").getAsString();
                    for (JsonElement element : manifest.getAsJsonArray("versions")) {
                        JsonObject version = element.getAsJsonObject();
                        if (latest.equals(version.get("id").getAsString())) {
                            return new String[]{latest, version.get("releaseTime").getAsString().substring(0, 10)};
                        }
                    }
                    return null;
                })
                .thenAcceptAsync(Schedulers.androidUIThread(), release -> {
                    if (release == null) return;
                    try {
                        Date parsed = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(release[1]);
                        title.setText(getContext().getString(R.string.nv_news_title_format, release[0]));
                        date.setText(DateFormat.getDateInstance(DateFormat.LONG).format(parsed));
                    } catch (Exception e) {
                        Logging.LOG.log(Level.WARNING, "Failed to show latest release", e);
                    }
                }).start();
    }
}
