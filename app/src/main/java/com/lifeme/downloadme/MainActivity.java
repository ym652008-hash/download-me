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
import android.view.ViewGroup;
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

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    private static final int TAB_HOME = 0, TAB_DOWNLOADS = 1, TAB_SETTINGS = 2, TAB_BROWSER = 3;

    private View screenHome, screenDownloads, screenSettings, screenBrowser, screenConfirm, viewLoading;
    private EditText etUrl;
    private RecyclerView rvDownloads;
    private LinearLayout emptyState;
    private TextView tvLoading, tvFolder, tvEngine, tvEngineStatus, tvDiag, tvConfig, tvConfirmTitle, tvConfirmLink, tvConfirmStatus;
    private ImageView ivThumb;
    private DownloadAdapter dlAdapter;
    private BottomNavigationView nav;
    private android.webkit.WebView webview;
    private android.widget.EditText etBrowserUrl;
    private android.widget.ProgressBar pbBrowser;
    private com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton fabGrab;
    private boolean videoFound = false;
    private View screenVault;
    private RecyclerView rvVault;
    private TextView tvVaultEmpty;
    private VaultAdapter vaultAdapter;
    private final List<VaultItem> vaultItems = new ArrayList<>();
    private int vaultTaps = 0;
    private long vaultTapStart = 0L;
    private long vaultLastTap = 0L;
    private VaultItem pendingExport = null;
    private ActivityResultLauncher<String[]> pickMedia;
    private ActivityResultLauncher<androidx.activity.result.IntentSenderRequest> deleteOriginal;
    private ActivityResultLauncher<String> createDoc;
    private boolean browserStarted = false;
    private String mediaCandidate = null;
    private String pendingDirect = null;
    private static final String UA_MOBILE =
            "Mozilla/5.0 (Linux; Android 14; SM-A155F) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final String JS_FIND_MEDIA =
            "(function(){var q=document.querySelectorAll('video[src],audio[src],video source,audio source,a[href]');"
                    + "for(var i=0;i<q.length;i++){var e=q[i];var u=e.src||e.href||'';"
                    + "if(/\\.(mp3|m4a|aac|ogg|wav|flac|opus|mp4|webm|m4v|mov)(\\?|$)/i.test(u))return u;}"
                    + "return '';})()";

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
        screenBrowser = findViewById(R.id.screen_browser);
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
            else if (id == R.id.nav_browser) showTab(TAB_BROWSER);
            else if (id == R.id.nav_downloads) showTab(TAB_DOWNLOADS);
            else showTab(TAB_SETTINGS);
            return true;
        });

        dlAdapter = new DownloadAdapter(DownloadManager.get(this).items(), new DownloadAdapter.Actions() {
            @Override public void onCancel(DownloadItem it) { DownloadManager.get(MainActivity.this).cancel(it); }
            @Override public void onRetry(DownloadItem it) { DownloadManager.get(MainActivity.this).retry(it); startDownloadService(); }
            @Override public void onOpen(DownloadItem it) { openItem(it); }
            @Override public void onDelete(DownloadItem it) { confirmDelete(it); }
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
            if (pendingDirect != null) {
                String d = pendingDirect;
                pendingDirect = null;
                startDirectDownload(d);
                return;
            }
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

        clearBrowsing();
        setupBrowser();
        setupVault();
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
        if (isFinishing()) clearBrowsing();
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
        screenBrowser.setVisibility(tab == TAB_BROWSER ? View.VISIBLE : View.GONE);
        screenConfirm.setVisibility(View.GONE);
        if (tab == TAB_DOWNLOADS) updateEmpty();
        if (tab == TAB_SETTINGS) refreshSettings();
        if (tab == TAB_BROWSER) {
            updateGrab();
            if (!browserStarted) {
                browserStarted = true;
                webview.loadUrl("https://www.google.com");
            }
        }
    }

    private void updateEmpty() {
        boolean empty = DownloadManager.get(this).items().isEmpty();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        rvDownloads.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void setupVault() {
        screenVault = findViewById(R.id.screen_vault);
        rvVault = findViewById(R.id.rv_vault);
        tvVaultEmpty = findViewById(R.id.tv_vault_empty);
        vaultAdapter = new VaultAdapter(vaultItems, this::showVaultItem);
        rvVault.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(this, 3));
        rvVault.setAdapter(vaultAdapter);

        pickMedia = registerForActivityResult(
                new androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
                uris -> { if (uris != null && !uris.isEmpty()) importIntoVault(uris); });

        deleteOriginal = registerForActivityResult(
                new androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult(),
                result -> toast(getString(result.getResultCode() == RESULT_OK
                        ? R.string.vault_original_deleted : R.string.vault_original_left)));

        createDoc = registerForActivityResult(
                new androidx.activity.result.contract.ActivityResultContracts.CreateDocument("*/*"),
                uri -> saveVaultCopy(uri));

        findViewById(R.id.btn_vault_add).setOnClickListener(v -> pickMedia.launch(new String[]{"image/*", "video/*"}));
        findViewById(R.id.btn_vault_close).setOnClickListener(v -> closeVault());
        findViewById(R.id.btn_vault_from_downloads).setOnClickListener(v -> pickFromDownloads());

        View zone = findViewById(R.id.vault_tap_zone);
        zone.setSoundEffectsEnabled(false);
        zone.setHapticFeedbackEnabled(false);
        zone.setOnClickListener(v -> {
            long now = android.os.SystemClock.elapsedRealtime();
            // four quick taps only: 1.5s from the first tap, and no gap longer than 0.6s
            if (vaultTaps == 0 || now - vaultTapStart > 1500 || now - vaultLastTap > 600) {
                vaultTaps = 0;
                vaultTapStart = now;
            }
            vaultTaps++;
            vaultLastTap = now;
            if (vaultTaps >= 4) {
                vaultTaps = 0;
                vaultTapStart = 0L;
                vaultLastTap = 0L;
                openVault();
            }
        });
    }

    /** Four taps land here: set the passcode the first time, ask for it after that. No recovery. */
    private void pickFromDownloads() {
        final List<DownloadItem> done = new ArrayList<>();
        for (DownloadItem it : DownloadManager.get(this).items()) {
            if (it.status == DownloadItem.DONE && it.fileName != null && !it.fileName.isEmpty()) done.add(it);
        }
        if (done.isEmpty()) { toast(getString(R.string.vault_no_downloads)); return; }
        String[] names = new String[done.size()];
        for (int i = 0; i < done.size(); i++) {
            DownloadItem it = done.get(i);
            names[i] = (it.title == null || it.title.isEmpty() ? it.fileName : it.title) + " · " + it.fileName;
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.vault_from_downloads)
                .setItems(names, (d, w) -> moveDownloadToVault(done.get(w)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Moves one finished download into the vault: file out of the folder, row out of the list. */
    private void moveDownloadToVault(final DownloadItem item) {
        new Thread(() -> {
            boolean ok = false;
            try {
                String uriStr = Prefs.folderUri(MainActivity.this);
                if (uriStr == null) throw new Exception("no folder");
                androidx.documentfile.provider.DocumentFile tree =
                        androidx.documentfile.provider.DocumentFile.fromTreeUri(MainActivity.this, Uri.parse(uriStr));
                androidx.documentfile.provider.DocumentFile f = tree == null ? null : tree.findFile(item.fileName);
                if (f == null) throw new Exception("missing");
                long srcSize = f.length();
                java.io.InputStream in = getContentResolver().openInputStream(f.getUri());
                VaultItem v = VaultStore.importStream(MainActivity.this, item.fileName,
                        VaultStore.mimeForName(item.fileName), in);
                if (VaultStore.file(MainActivity.this, v).length() == srcSize) {
                    f.delete();
                    ok = true;
                }
            } catch (Throwable ignored) { }
            final boolean done = ok;
            runOnUiThread(() -> {
                if (done) {
                    DownloadManager.get(MainActivity.this).remove(item);
                    refreshVault();
                    dlAdapter.notifyDataSetChanged();
                    updateEmpty();
                    toast(getString(R.string.vault_moved));
                } else {
                    toast(getString(R.string.err_generic));
                }
            });
        }).start();
    }

    private void openVault() {
        if (Prefs.vaultPin(this).isEmpty()) askSetPin();
        else askUnlock();
    }

    private android.widget.EditText pinField() {
        android.widget.EditText et = new android.widget.EditText(this);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setGravity(android.view.Gravity.CENTER);
        et.setTextSize(22);
        et.setPadding(30, 30, 30, 30);
        return et;
    }

    private static String pinHash(String salt, String code) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((salt + ":" + code).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private void askSetPin() {
        final android.widget.EditText et = pinField();
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.vault_pin_set_title)
                .setMessage(R.string.vault_pin_set_body)
                .setView(et)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    String code = et.getText().toString().trim();
                    if (code.length() < 4) { toast(getString(R.string.vault_pin_short)); askSetPin(); return; }
                    askConfirmPin(code);
                })
                .show();
    }

    private void askConfirmPin(final String first) {
        final android.widget.EditText et = pinField();
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.vault_pin_confirm_title)
                .setView(et)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    String second = et.getText().toString().trim();
                    if (!second.equals(first)) { toast(getString(R.string.vault_pin_mismatch)); askSetPin(); return; }
                    String salt = UUID.randomUUID().toString().substring(0, 8);
                    Prefs.setVaultPin(MainActivity.this, salt + ":" + pinHash(salt, first));
                    toast(getString(R.string.vault_pin_saved));
                    openVaultDirect();
                })
                .show();
    }

    private void askUnlock() {
        final android.widget.EditText et = pinField();
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.vault_pin_enter_title)
                .setView(et)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    String code = et.getText().toString().trim();
                    if (checkPin(code)) openVaultDirect();
                    else toast(getString(R.string.vault_pin_wrong));
                })
                .show();
    }

    private boolean checkPin(String code) {
        String stored = Prefs.vaultPin(this);
        int i = stored.indexOf(':');
        if (i <= 0) return false;
        String salt = stored.substring(0, i);
        String hash = stored.substring(i + 1);
        return hash.equals(pinHash(salt, code));
    }

    private void openVaultDirect() {
        refreshVault();
        screenVault.setVisibility(View.VISIBLE);
        screenConfirm.setVisibility(View.GONE);
    }

    private void closeVault() { screenVault.setVisibility(View.GONE); }

    private void refreshVault() {
        vaultItems.clear();
        vaultItems.addAll(VaultStore.list(this));
        vaultAdapter.notifyDataSetChanged();
        boolean empty = vaultItems.isEmpty();
        tvVaultEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        rvVault.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void importIntoVault(final List<Uri> uris) {
        new Thread(() -> {
            int ok = 0;
            List<Uri> originals = new ArrayList<>();
            for (Uri u : uris) {
                try {
                    VaultStore.importUri(MainActivity.this, u);
                    ok++;
                    originals.add(u);
                } catch (Throwable ignored) { }
            }
            final int imported = ok;
            runOnUiThread(() -> {
                refreshVault();
                if (imported > 0) toast(getString(R.string.vault_imported));
                if (!originals.isEmpty()) deleteOriginals(originals);
            });
        }).start();
    }

    private void deleteOriginals(List<Uri> uris) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                android.app.PendingIntent pi = android.provider.MediaStore.createDeleteRequest(getContentResolver(), uris);
                deleteOriginal.launch(new androidx.activity.result.IntentSenderRequest.Builder(pi.getIntentSender()).build());
                return;
            } catch (Throwable ignored) { }
        }
        new Thread(() -> {
            int n = 0;
            for (Uri u : uris) {
                try { n += getContentResolver().delete(u, null, null); } catch (Throwable ignored) { }
            }
            final int deleted = n;
            runOnUiThread(() -> toast(getString(deleted > 0 ? R.string.vault_original_deleted : R.string.vault_original_left)));
        }).start();
    }

    private void showVaultItem(final VaultItem item) {
        try {
            File f = VaultStore.file(this, item);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(getColor(R.color.bg_deep));
            int pad = (int) (12 * getResources().getDisplayMetrics().density);
            box.setPadding(pad, pad, pad, pad);

            if (item.video) {
                android.widget.VideoView vv = new android.widget.VideoView(this);
                android.widget.MediaController mc = new android.widget.MediaController(this);
                mc.setAnchorView(vv);
                vv.setMediaController(mc);
                vv.setVideoPath(f.getAbsolutePath());
                box.addView(vv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                vv.start();
            } else {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setImageBitmap(android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath()));
                box.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            }

            LinearLayout buttons = new LinearLayout(this);
            buttons.setOrientation(LinearLayout.VERTICAL);
            buttons.setPadding(0, pad, 0, 0);
            LinearLayout row1 = new LinearLayout(this);
            row1.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            buttons.addView(row1);
            buttons.addView(row2);

            final androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setView(box).create();
            int bh = (int) (46 * getResources().getDisplayMetrics().density);
            row1.addView(vaultBtn(getString(R.string.vault_return), bh, () -> { dialog.dismiss(); returnToGallery(item); }),
                    rowLp(bh, 4));
            row1.addView(vaultBtn(getString(R.string.vault_share), bh, () -> { dialog.dismiss(); exportItem(item); }),
                    rowLp(bh, 4));
            row2.addView(vaultBtn(getString(R.string.delete), bh, () -> { dialog.dismiss(); confirmVaultDelete(item); }),
                    rowLp(bh, 4));
            row2.addView(vaultBtn(getString(R.string.close), bh, () -> dialog.dismiss()),
                    rowLp(bh, 4));
            box.addView(buttons);
            dialog.show();
        } catch (Throwable t) {
            toast(getString(R.string.err_generic));
        }
    }

    private android.widget.Button vaultBtn(String label, int height, final Runnable action) {
        androidx.appcompat.widget.AppCompatButton b = new androidx.appcompat.widget.AppCompatButton(this);
        b.setText(label);
        b.setTextColor(getColor(R.color.text));
        b.setTextSize(13);
        b.setBackgroundResource(R.drawable.btn_outline);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private LinearLayout.LayoutParams rowLp(int height, int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height, 1f);
        lp.setMargins(margin, 0, margin, 0);
        return lp;
    }

    /** Puts the item back where the gallery and music apps see it, then removes the vault copy. */
    private void returnToGallery(final VaultItem item) {
        new Thread(() -> {
            boolean ok = false;
            try {
                File src = VaultStore.file(MainActivity.this, item);
                String mime = VaultStore.mimeFor(item);
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, item.name);
                cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime);
                if (Build.VERSION.SDK_INT >= 29) {
                    cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, galleryDir(item));
                }
                Uri collection;
                if (item.audio) collection = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                else if (item.video) collection = android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                else collection = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI;

                Uri target = getContentResolver().insert(collection, cv);
                if (target != null) {
                    java.io.InputStream in = new java.io.FileInputStream(src);
                    java.io.OutputStream out = getContentResolver().openOutputStream(target);
                    long written = 0;
                    if (out != null) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); written += n; }
                        out.flush();
                        out.close();
                    }
                    in.close();
                    ok = written == src.length();
                }
                if (ok) VaultStore.delete(MainActivity.this, item);
            } catch (Throwable ignored) { }
            final boolean done = ok;
            runOnUiThread(() -> {
                if (done) {
                    refreshVault();
                    toast(getString(R.string.vault_returned));
                } else {
                    toast(getString(R.string.vault_return_failed));
                }
            });
        }).start();
    }

    private String galleryDir(VaultItem item) {
        if (item.audio) return android.os.Environment.DIRECTORY_MUSIC + "/Download me";
        if (item.video) return android.os.Environment.DIRECTORY_MOVIES + "/Download me";
        return android.os.Environment.DIRECTORY_PICTURES + "/Download me";
    }

    private void exportItem(VaultItem item) {
        try {
            File f = VaultStore.file(this, item);
            Uri uri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(VaultStore.mimeFor(item));
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, getString(R.string.vault_export)));
        } catch (Throwable t) {
            toast(getString(R.string.err_generic));
        }
    }

    private void saveVaultCopy(Uri target) {
        if (target == null || pendingExport == null) return;
        final VaultItem item = pendingExport;
        pendingExport = null;
        new Thread(() -> {
            boolean ok = false;
            try {
                File src = VaultStore.file(MainActivity.this, item);
                java.io.InputStream in = new java.io.FileInputStream(src);
                java.io.OutputStream out = getContentResolver().openOutputStream(target, "w");
                if (out != null) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    out.flush();
                    out.close();
                    ok = true;
                }
                in.close();
            } catch (Throwable ignored) { }
            final boolean saved = ok;
            runOnUiThread(() -> toast(getString(saved ? R.string.vault_imported : R.string.err_generic)));
        }).start();
    }

    private void confirmVaultDelete(final VaultItem item) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.delete_title)
                .setMessage(R.string.vault_delete_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    VaultStore.delete(MainActivity.this, item);
                    refreshVault();
                    toast(getString(R.string.vault_deleted));
                })
                .show();
    }

    private void setupBrowser() {
        webview = findViewById(R.id.webview);
        etBrowserUrl = findViewById(R.id.et_browser_url);
        pbBrowser = findViewById(R.id.pb_browser);
        fabGrab = findViewById(R.id.fab_grab);

        android.webkit.WebSettings ws = webview.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setMediaPlaybackRequiresUserGesture(true);
        ws.setSupportMultipleWindows(false);
        ws.setUserAgentString(UA_MOBILE);
        ws.setCacheMode(android.webkit.WebSettings.LOAD_NO_CACHE);
        ws.setSaveFormData(false);
        try { ws.setSavePassword(false); } catch (Throwable ignored) { }
        ws.setGeolocationEnabled(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webview, false);
        webview.setSaveEnabled(false);

        webview.setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override public void onProgressChanged(android.webkit.WebView v, int p) {
                pbBrowser.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
                pbBrowser.setProgress(p);
            }
        });

        webview.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public void onPageStarted(android.webkit.WebView v, String url, android.graphics.Bitmap favicon) {
                videoFound = false;
                mediaCandidate = null;
                updateGrab();
            }

            @Override public void onPageFinished(android.webkit.WebView v, String url) {
                pbBrowser.setVisibility(View.GONE);
                if (url != null && !url.isEmpty()) etBrowserUrl.setText(url);
                updateGrab();
                try {
                    v.evaluateJavascript(JS_FIND_MEDIA, value -> {
                        String found = cleanJsString(value);
                        if (found != null && !found.startsWith("http")) found = null;
                        if (found != null && !found.isEmpty()) {
                            mediaCandidate = found;
                            updateGrab();
                        }
                    });
                } catch (Throwable ignored) { }
            }

            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(
                    android.webkit.WebView v, android.webkit.WebResourceRequest req) {
                try {
                    String raw = req.getUrl().toString();
                    String u = raw.toLowerCase();
                    boolean media = u.contains(".mp3") || u.contains(".m4a") || u.contains(".aac")
                            || u.contains(".ogg") || u.contains(".opus") || u.contains(".flac")
                            || u.contains(".mp4") || u.contains(".webm") || u.contains(".m4v")
                            || u.contains(".m3u8") || u.contains(".mpd") || u.contains("videoplayback");
                    if (media) {
                        if (isDirectFile(u) && raw.startsWith("http")) mediaCandidate = raw;
                        if (!videoFound) {
                            videoFound = true;
                            runOnUiThread(() -> updateGrab());
                        } else if (isDirectFile(u)) {
                            runOnUiThread(() -> updateGrab());
                        }
                    }
                } catch (Throwable ignored) { }
                return null;
            }
        });

        webview.setDownloadListener((url, ua, cd, mime, len) -> {
            if (url != null && url.startsWith("http")) fetchAndShowFormats(url);
        });

        findViewById(R.id.btn_browser_go).setOnClickListener(v -> loadTypedUrl());
        findViewById(R.id.btn_browser_back).setOnClickListener(v -> {
            if (webview.canGoBack()) webview.goBack();
        });
        etBrowserUrl.setOnEditorActionListener((v, actionId, event) -> {
            loadTypedUrl();
            return true;
        });
        fabGrab.setOnClickListener(v -> {
            String url = currentPageUrl();
            if (url == null) { toast(getString(R.string.empty_url)); return; }
            if (isLoginPage(url)) { showError(getString(R.string.err_login)); return; }
            if (isWatchPage(url)) { fetchAndShowFormats(url); return; }
            if (mediaCandidate != null) { showGrabChooser(url); return; }
            fetchAndShowFormats(url);
        });
    }

    private String currentPageUrl() {
        String url = webview == null ? null : webview.getUrl();
        if (url == null || url.isEmpty()) url = etBrowserUrl == null ? null : etBrowserUrl.getText().toString().trim();
        if (url == null || url.isEmpty()) return null;
        if (!url.startsWith("http")) return null;
        return url;
    }

    private void loadTypedUrl() {
        String raw = etBrowserUrl.getText().toString().trim();
        if (raw.isEmpty()) return;
        String url = extractUrl(raw);
        if (url == null) {
            url = raw.contains(" ") || !raw.contains(".")
                    ? "https://www.google.com/search?q=" + android.net.Uri.encode(raw)
                    : "https://" + raw;
        }
        videoFound = false;
        updateGrab();
        webview.loadUrl(url);
    }

    private static boolean isDirectFile(String lowerUrl) {
        return lowerUrl.contains(".mp3") || lowerUrl.contains(".m4a") || lowerUrl.contains(".aac")
                || lowerUrl.contains(".ogg") || lowerUrl.contains(".opus") || lowerUrl.contains(".flac")
                || lowerUrl.contains(".mp4") || lowerUrl.contains(".webm") || lowerUrl.contains(".m4v");
    }

    /** Pages that only exist to authenticate: the app never asks him to sign in. */
    private static boolean isLoginPage(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return u.contains("accounts.google.com") || u.contains("/login") || u.contains("/signin")
                || u.contains("/sign_in") || u.contains("/auth") || u.contains("passport.")
                || u.contains("facebook.com/login") || u.contains("/register") || u.contains("/signup");
    }

    private static boolean isWatchPage(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        return (u.contains("youtube.com/watch") || u.contains("youtu.be/") || u.contains("youtube.com/shorts/")
                || u.contains("m.youtube.com/watch") || u.contains("facebook.com/") && u.contains("/videos/")
                || u.contains("tiktok.com/") && u.contains("/video/") || u.contains("instagram.com/") && (u.contains("/reel/") || u.contains("/p/")));
    }

    private static String cleanJsString(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.equals("null") || s.isEmpty()) return null;
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() > 1) s = s.substring(1, s.length() - 1);
        s = s.replace("\\/", "/");
        return s;
    }

    private void showGrabChooser(final String pageUrl) {
        final String direct = mediaCandidate;
        String name = direct == null ? "" : android.net.Uri.parse(direct).getLastPathSegment();
        String[] items = new String[]{
                getString(R.string.grab_direct) + (name == null || name.isEmpty() ? "" : " · " + name),
                getString(R.string.grab_quality)
        };
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.choose_quality)
                .setItems(items, (d, which) -> {
                    if (which == 0 && direct != null) startDirectDownload(direct);
                    else fetchAndShowFormats(pageUrl);
                })
                .show();
    }

    private void startDirectDownload(String url) {
        if (Prefs.folderUri(this) == null) {
            pendingDirect = url;
            toast(getString(R.string.need_folder));
            folderLauncher.launch(null);
            return;
        }
        DownloadItem it = new DownloadItem();
        it.id = UUID.randomUUID().toString().replace("-", "");
        it.url = url;
        it.direct = true;
        it.referer = currentPageUrl();
        String name = android.net.Uri.parse(url).getLastPathSegment();
        it.title = name == null ? url : android.net.Uri.decode(name);
        String lower = url.toLowerCase();
        it.kind = (lower.contains(".mp3") || lower.contains(".m4a") || lower.contains(".aac")
                || lower.contains(".ogg") || lower.contains(".opus") || lower.contains(".flac")) ? 1 : 0;
        it.label = getString(R.string.direct_file);
        it.status = DownloadItem.QUEUED;
        it.createdAt = System.currentTimeMillis();
        DownloadManager.get(this).enqueue(it);
        startDownloadService();
        nav.setSelectedItemId(R.id.nav_downloads);
        showTab(TAB_DOWNLOADS);
    }

    /** Incognito-style: nothing about browsing is kept on the device. */
    private void clearBrowsing() {
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
            android.webkit.WebStorage.getInstance().deleteAllData();
            android.webkit.WebViewDatabase db = android.webkit.WebViewDatabase.getInstance(this);
            db.clearFormData();
            db.clearHttpAuthUsernamePassword();
            if (webview != null) {
                webview.clearHistory();
                webview.clearCache(true);
                webview.clearFormData();
                webview.clearSslPreferences();
            }
        } catch (Throwable ignored) { }
    }

    private void updateGrab() {
        if (fabGrab == null) return;
        String url = currentPageUrl();
        boolean ready = url != null;
        fabGrab.setVisibility(ready ? View.VISIBLE : View.GONE);
        int label;
        if (isWatchPage(url)) label = R.string.grab_watch;
        else if (mediaCandidate != null) label = R.string.grab_found;
        else label = R.string.grab_page;
        fabGrab.setText(getString(label));
    }

    @Override public void onBackPressed() {
        if (screenVault != null && screenVault.getVisibility() == View.VISIBLE) {
            closeVault();
            return;
        }
        if (screenBrowser != null && screenBrowser.getVisibility() == View.VISIBLE
                && webview != null && webview.canGoBack()) {
            webview.goBack();
            return;
        }
        super.onBackPressed();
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
                Prefs.setLastError(MainActivity.this, detail);
                final String friendly = Engine.isReady() ? friendlyError(detail) : getString(R.string.engine_failed);
                runOnUiThread(() -> {
                    hideLoading();
                    if (forConfirm) {
                        tvConfirmTitle.setText(R.string.unsupported_short);
                        tvConfirmStatus.setText(friendly);
                        findViewById(R.id.btn_confirm_yes).setEnabled(false);
                    } else {
                        showError(friendly);
                    }
                    refreshSettings();
                });
            }
        }).start();
    }

    private void fetchAndShowFormats(final String url) {
        RemoteConfig cfg = RemoteConfig.peek();
        if (cfg != null && cfg.killSwitch && cfg.killMessage != null && !cfg.killMessage.isEmpty()) {
            showError(cfg.killMessage);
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
                if (err == null) {
                    toast(getString(R.string.engine_updated));
                } else {
                    Prefs.setLastError(MainActivity.this, err);
                    showError(getString(R.string.engine_failed));
                }
            });
        }).start();
    }

    private void refreshSettings() {
        String name = Prefs.folderName(this);
        tvFolder.setText(name == null || name.isEmpty() ? getString(R.string.folder_not_set) : name);
        tvEngine.setText("yt-dlp");
        updateEngineStatus();
        String lastErr = Prefs.lastError(this);
        tvDiag.setText(getString(R.string.diag_label) + ": " + Engine.nativeCheck(this)
                + (lastErr == null || lastErr.isEmpty() ? "" : "\n" + lastErr));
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

    /** One short Arabic line for the user; the raw yt-dlp text stays in Settings diagnostics. */
    private String friendlyError(String raw) {
        String l = raw == null ? "" : raw.toLowerCase();
        if (l.contains("requested format") || l.contains("format is not available")) return getString(R.string.err_format);
        if (l.contains("sign in") || l.contains("login") || l.contains("log in") || l.contains("authentication")
                || l.contains("cookies") || l.contains("account")) return getString(R.string.err_login);
        if (l.contains("bot") || l.contains("confirm you")) return getString(R.string.err_bot);
        if (l.contains("unsupported") || l.contains("unable to extract") || l.contains("not a valid url")) return getString(R.string.unsupported);
        if (l.contains("timed out") || l.contains("timeout")) return getString(R.string.err_timeout);
        if (l.contains("getaddrinfo") || l.contains("network") || l.contains("unable to download")) return getString(R.string.err_network);
        return getString(R.string.err_generic);
    }

    private void showError(String friendly) {
        try {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(R.string.unsupported_short)
                    .setMessage(friendly)
                    .setPositiveButton(R.string.ok, null)
                    .show();
        } catch (Throwable t) {
            toast(friendly);
        }
    }

    private void confirmDelete(final DownloadItem it) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.delete_title)
                .setMessage(R.string.delete_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> deleteItem(it))
                .show();
    }

    private void deleteItem(final DownloadItem it) {
        final DownloadManager dm = DownloadManager.get(this);
        if (it.status == DownloadItem.RUNNING || it.status == DownloadItem.QUEUED) dm.cancel(it);
        new Thread(() -> {
            boolean fileGone = true;
            try {
                String uriStr = Prefs.folderUri(MainActivity.this);
                if (uriStr != null && it.fileName != null && !it.fileName.isEmpty()) {
                    DocumentFile tree = DocumentFile.fromTreeUri(MainActivity.this, Uri.parse(uriStr));
                    DocumentFile f = tree == null ? null : tree.findFile(it.fileName);
                    if (f != null) fileGone = f.delete();
                }
            } catch (Throwable t) {
                fileGone = false;
            }
            final boolean gone = fileGone;
            runOnUiThread(() -> {
                dm.remove(it);
                dlAdapter.notifyDataSetChanged();
                updateEmpty();
                toast(getString(gone ? R.string.deleted : R.string.delete_failed));
            });
        }).start();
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
