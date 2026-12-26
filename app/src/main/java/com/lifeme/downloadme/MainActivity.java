package com.lifeme.downloadme;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.documentfile.provider.DocumentFile;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.yausername.youtubedl_android.mapper.VideoInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    private static final int TAB_HOME = 0, TAB_DOWNLOADS = 1, TAB_SETTINGS = 2;

    private View screenHome, screenDownloads, screenSettings, screenConfirm, viewLoading;
    private EditText etUrl;
    private RecyclerView rvDownloads;
    private LinearLayout emptyState;
    private TextView tvLoading, tvFolder, tvEngine, tvEngineStatus, tvDiag, tvConfig, tvConfirmTitle, tvConfirmLink, tvConfirmStatus;
    private ImageView ivThumb;
    private DownloadAdapter dlAdapter;
    private BottomNavigationView nav;

    private String pendingUrl;
    private VideoInfo pendingInfo;
    private String pendingSelector;
    private String pendingLabel;
    private String pendingAudio;
    private int pendingKind;

    private ActivityResultLauncher<Uri> folderLauncher;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (dlAdapter != null) dlAdapter.notifyDataSetChanged();
            updateEmpty();
        }
    };

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);

        screenHome = findViewById(R.id.screen_home);
        screenDownloads = findViewById(R.id.screen_downloads);
        screenSettings = findViewById(R.id.screen_settings);
        screenConfirm = findViewById(R.id.screen_confirm);
        viewLoading = findViewById(R.id.view_loading);
        etUrl = findViewById(R.id.et_url);
        rvDownloads = findViewById(R.id.rv_downloads);
        emptyState = findViewById(R.id.empty_state);
        tvLoading = findViewById(R.id.tv_loading);
        tvFolder = findViewById(R.id.tv_folder);
        tvEngine = findViewById(R.id.tv_engine);
        tvEngineStatus = findViewById(R.id.tv_engine_status);
        tvDiag = findViewById(R.id.tv_diag);
        tvConfig = findViewById(R.id.tv_config);
        tvConfirmTitle = findViewById(R.id.tv_confirm_title);
        tvConfirmLink = findViewById(R.id.tv_confirm_link);
        tvConfirmStatus = findViewById(R.id.tv_confirm_status);
        ivThumb = findViewById(R.id.iv_thumb);
        nav = findViewById(R.id.nav);

        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) showTab(TAB_HOME);
            else if (id == R.id.nav_downloads) showTab(TAB_DOWNLOADS);
            else showTab(TAB_SETTINGS);
            return true;
        });

        dlAdapter = new DownloadAdapter(DownloadManager.get(this).items(), new DownloadAdapter.Actions() {
            @Override public void onCancel(DownloadItem it) { DownloadManager.get(MainActivity.this).cancel(it); }
            @Override public void onRetry(DownloadItem it) { DownloadManager.get(MainActivity.this).retry(it); startDownloadService(); }
            @Override public void onOpen(DownloadItem it) { openItem(it); }
        });
        rvDownloads.setLayoutManager(new LinearLayoutManager(this));
        rvDownloads.setAdapter(dlAdapter);

        folderLauncher = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
            if (uri == null) return;
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Throwable ignored) { }
            Prefs.setFolderUri(this, uri.toString());
            DocumentFile df = DocumentFile.fromTreeUri(this, uri);
            Prefs.setFolderName(this, df != null && df.getName() != null ? df.getName() : uri.getLastPathSegment());
            refreshSettings();
            if (pendingSelector != null && pendingUrl != null) {
                String sel = pendingSelector, label = pendingLabel, audio = pendingAudio;
                int kind = pendingKind;
                pendingSelector = null;
                startDownload(pendingUrl, pendingInfo, sel, label, kind, audio);
            }
        });

        findViewById(R.id.btn_paste).setOnClickListener(v -> pasteLink());
        findViewById(R.id.btn_fetch).setOnClickListener(v -> {
            String url = extractUrl(etUrl.getText().toString());
            if (url == null) { toast(getString(R.string.invalid_link)); return; }
            etUrl.setText(url);
            fetchAndShowFormats(url);
        });
        findViewById(R.id.btn_folder).setOnClickListener(v -> folderLauncher.launch(null));
        findViewById(R.id.btn_update).setOnClickListener(v -> updateEngine());
        findViewById(R.id.btn_confirm_yes).setOnClickListener(v -> {
            if (pendingInfo == null || pendingUrl == null) return;
            fetchAndShowFormats(pendingUrl);
        });
        findViewById(R.id.btn_confirm_no).setOnClickListener(v -> hideConfirm());

        MaterialButtonToggleGroup toggle = findViewById(R.id.toggle_lang);
        toggle.check("en".equals(Prefs.lang(this)) ? R.id.btn_lang_en : R.id.btn_lang_ar);
        toggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            String lang = checkedId == R.id.btn_lang_en ? "en" : "ar";
            if (!lang.equals(Prefs.lang(this))) {
                Prefs.setLang(this, lang);
                recreate();
            }
        });

        DownloadManager.get(this).addListener(refresh);
        refreshSettings();
        showTab(TAB_HOME);
        askNotifications();
        handleIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override protected void onDestroy() {
        DownloadManager.get(this).removeListener(refresh);
        super.onDestroy();
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
        }
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        String text = null;
        if (Intent.ACTION_SEND.equals(action)) {
            text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text == null && intent.getClipData() != null && intent.getClipData().getItemCount() > 0) {
                text = intent.getClipData().getItemAt(0).coerceToText(this).toString();
            }
        } else if (Intent.ACTION_VIEW.equals(action) && intent.getData() != null) {
            text = intent.getData().toString();
        }
        if (text == null) return;
        String url = extractUrl(text);
        if (url == null) return;
        showConfirm(url);
        intent.setAction(null);
    }

    private static final Pattern URL_RE = Pattern.compile("https?://[^\\s\"'<>]+");

    public static String extractUrl(String text) {
        if (text == null) return null;
        Matcher m = URL_RE.matcher(text);
        if (!m.find()) return null;
        String url = m.group();
        while (url.endsWith(".") || url.endsWith(",") || url.endsWith(")") || url.endsWith("]")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    private void pasteLink() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                String url = extractUrl(t == null ? null : t.toString());
                etUrl.setText(url != null ? url : t);
            }
        } catch (Throwable ignored) { }
    }

    private void showTab(int tab) {
        screenHome.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        screenDownloads.setVisibility(tab == TAB_DOWNLOADS ? View.VISIBLE : View.GONE);
        screenSettings.setVisibility(tab == TAB_SETTINGS ? View.VISIBLE : View.GONE);
        screenConfirm.setVisibility(View.GONE);
        if (tab == TAB_DOWNLOADS) updateEmpty();
        if (tab == TAB_SETTINGS) refreshSettings();
    }

    private void updateEmpty() {
        boolean empty = DownloadManager.get(this).items().isEmpty();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        rvDownloads.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void showLoading(int res) {
        tvLoading.setText(res);
        viewLoading.setVisibility(View.VISIBLE);
    }

    private void hideLoading() { viewLoading.setVisibility(View.GONE); }

    private void showConfirm(String url) {
        pendingUrl = url;
        pendingInfo = null;
        screenConfirm.setVisibility(View.VISIBLE);
        tvConfirmTitle.setText("");
        tvConfirmLink.setText(url);
        tvConfirmStatus.setText(R.string.loading_info);
        ivThumb.setImageDrawable(null);
        findViewById(R.id.btn_confirm_yes).setEnabled(false);
        fetchInfo(url, true);
    }

    private void hideConfirm() {
        screenConfirm.setVisibility(View.GONE);
        pendingUrl = null;
        pendingInfo = null;
    }

    private void fetchInfo(final String url, final boolean forConfirm) {
        new Thread(() -> {
            try {
                RemoteConfig.awaitFresh(2500);
                VideoInfo info = Engine.info(MainActivity.this, url);
                runOnUiThread(() -> {
                    if (forConfirm) {
                        pendingInfo = info;
                        String title = info.getTitle() != null && !info.getTitle().isEmpty() ? info.getTitle() : info.getFulltitle();
                        tvConfirmTitle.setText(title);
                        Thumbs.load(ivThumb, info.getThumbnail());
                        String extra = Fmt.duration(info.getDuration());
                        tvConfirmStatus.setText(extra.isEmpty() ? getString(R.string.confirm_question) : extra);
                        findViewById(R.id.btn_confirm_yes).setEnabled(true);
                    } else {
                        showFormats(url, info);
                    }
                    hideLoading();
                });
            } catch (Throwable t) {
                final String detail = Engine.describe(t);
                final String friendly = Engine.isReady() ? getString(R.string.unsupported) : getString(R.string.engine_failed);
                runOnUiThread(() -> {
                    hideLoading();
                    if (forConfirm) {
                        tvConfirmTitle.setText(R.string.unsupported_short);
                        tvConfirmStatus.setText(friendly + "\n\n" + detail);
                        findViewById(R.id.btn_confirm_yes).setEnabled(false);
                    } else {
                        showError(friendly, detail);
                    }
                    refreshSettings();
                });
            }
        }).start();
    }

    private void fetchAndShowFormats(final String url) {
        RemoteConfig cfg = RemoteConfig.peek();
        if (cfg != null && cfg.killSwitch && cfg.killMessage != null && !cfg.killMessage.isEmpty()) {
            showError(getString(R.string.unsupported_short), cfg.killMessage);
            return;
        }
        showLoading(Engine.isReady() ? R.string.loading_formats : R.string.loading_engine);
        fetchInfo(url, false);
    }

    private void showFormats(final String url, final VideoInfo info) {
        final List<Formats.Option> options = Formats.build(this, info);
        View v = LayoutInflater.from(this).inflate(R.layout.sheet_formats, null);
        TextView title = v.findViewById(R.id.tv_format_title);
        String t = info.getTitle() != null ? info.getTitle() : url;
        title.setText(t);
        RecyclerView rv = v.findViewById(R.id.rv_formats);
        rv.setLayoutManager(new LinearLayoutManager(this));
        final BottomSheetDialog dialog = new BottomSheetDialog(this);
        List<Object> rows = new ArrayList<>();
        rows.add(getString(R.string.section_video));
        for (Formats.Option o : options) if (o.kind == 0) rows.add(o);
        rows.add(getString(R.string.section_audio));
        for (Formats.Option o : options) if (o.kind == 1) rows.add(o);
        rv.setAdapter(new FormatAdapter(rows, o -> {
            dialog.dismiss();
            startDownload(url, info, o.selector, o.label, o.kind, o.audioFmt);
        }));
        dialog.setContentView(v);
        dialog.show();
    }

    private void startDownload(String url, VideoInfo info, String selector, String label, int kind, String audioFmt) {
        if (Prefs.folderUri(this) == null) {
            pendingUrl = url;
            pendingInfo = info;
            pendingSelector = selector;
            pendingLabel = label;
            pendingKind = kind;
            pendingAudio = audioFmt;
            toast(getString(R.string.need_folder));
            folderLauncher.launch(null);
            return;
        }
        DownloadItem it = new DownloadItem();
        it.id = UUID.randomUUID().toString().replace("-", "");
        it.url = url;
        it.title = info != null && info.getTitle() != null ? info.getTitle() : url;
        it.thumb = info != null && info.getThumbnail() != null ? info.getThumbnail() : "";
        it.selector = selector;
        it.label = label;
        it.kind = kind;
        it.audioFmt = audioFmt == null ? "" : audioFmt;
        it.status = DownloadItem.QUEUED;
        it.createdAt = System.currentTimeMillis();
        DownloadManager.get(this).enqueue(it);
        startDownloadService();
        screenConfirm.setVisibility(View.GONE);
        nav.setSelectedItemId(R.id.nav_downloads);
        showTab(TAB_DOWNLOADS);
    }

    private void startDownloadService() {
        try {
            Intent i = new Intent(this, DownloadService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i);
            else startService(i);
        } catch (Throwable ignored) { }
    }

    private void updateEngine() {
        showLoading(R.string.engine_updating);
        new Thread(() -> {
            final String err = Engine.update(MainActivity.this);
            runOnUiThread(() -> {
                hideLoading();
                refreshSettings();
                if (err == null) toast(getString(R.string.engine_updated));
                else showError(getString(R.string.engine_failed), err);
            });
        }).start();
    }

    private void refreshSettings() {
        String name = Prefs.folderName(this);
        tvFolder.setText(name == null || name.isEmpty() ? getString(R.string.folder_not_set) : name);
        tvEngine.setText("yt-dlp");
        updateEngineStatus();
        tvDiag.setText(getString(R.string.diag_label) + ": " + Engine.nativeCheck(this));
        RemoteConfig cfg = RemoteConfig.get(this);
        String src = "remote".equals(cfg.source) ? getString(R.string.cfg_remote)
                : "cache".equals(cfg.source) ? getString(R.string.cfg_cached) : getString(R.string.cfg_builtin);
        String when = cfg.updatedAt > 0 ? " · " + android.text.format.DateFormat.format("dd/MM HH:mm", cfg.updatedAt) : "";
        tvConfig.setText(getString(R.string.cfg_label) + ": " + src + when + " · " + getString(R.string.cfg_tap));
        tvConfig.setOnClickListener(v -> refreshRules());
    }

    private void updateEngineStatus() {
        if (tvEngineStatus == null) return;
        if (Engine.isReady()) {
            tvEngineStatus.setText(getString(R.string.engine_ready) + (Engine.isFfmpegReady() ? "" : " (ffmpeg ✗)"));
            new Thread(() -> {
                final String ver = Engine.version(MainActivity.this);
                if (ver != null && !ver.isEmpty()) {
                    runOnUiThread(() -> {
                        tvEngine.setText("yt-dlp " + ver);
                        tvEngineStatus.setText(getString(R.string.engine_ready) + (Engine.isFfmpegReady() ? "" : " (ffmpeg ✗)"));
                    });
                }
            }).start();
        } else if (Engine.lastError() != null) {
            tvEngineStatus.setText(getString(R.string.engine_not_ready) + ": " + Engine.lastError());
        } else {
            tvEngineStatus.setText(getString(R.string.engine_not_ready) + " (" + Engine.stage() + ")");
            new Thread(() -> {
                try { Engine.init(MainActivity.this); } catch (Throwable ignored) { }
                runOnUiThread(this::updateEngineStatus);
            }).start();
        }
    }

    private void refreshRules() {
        toast(getString(R.string.cfg_refreshing));
        new Thread(() -> {
            final boolean ok = RemoteConfig.refresh(MainActivity.this);
            runOnUiThread(() -> {
                refreshSettings();
                toast(ok ? getString(R.string.cfg_refreshed) : getString(R.string.cfg_refresh_failed));
            });
        }).start();
    }

    private void showError(String friendly, String detail) {
        try {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(friendly)
                    .setMessage(detail)
                    .setPositiveButton(R.string.ok, null)
                    .show();
        } catch (Throwable t) {
            toast(friendly + " " + detail);
        }
    }

    private void openItem(DownloadItem it) {
        try {
            String uriStr = Prefs.folderUri(this);
            if (uriStr == null || it.fileName == null || it.fileName.isEmpty()) return;
            DocumentFile tree = DocumentFile.fromTreeUri(this, Uri.parse(uriStr));
            DocumentFile f = tree == null ? null : tree.findFile(it.fileName);
            if (f == null) { toast(getString(R.string.need_folder)); return; }
            String mime = it.fileName.endsWith(".mp3") ? "audio/*" : it.fileName.endsWith(".m4a") ? "audio/*" : "video/*";
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(f.getUri(), mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, getString(R.string.open)));
        } catch (Throwable t) {
            toast(getString(R.string.no_app_for_link));
        }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
