package jp.latte.icocareader;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.NfcF;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

public class MainActivity extends Activity implements NfcAdapter.ReaderCallback {

    private static final String PREFS = "icoca_reader";
    private static final String KEY_READINGS = "readings_json";
    private static final String KEY_DRIVE_URI = "drive_uri";
    private static final String KEY_DARK = "dark_mode";
    private static final int REQ_CREATE_DOC = 1001;
    private static final int SERVICE_BALANCE = 0x008B;
    private static final int SERVICE_HISTORY = 0x090F;

    private NfcAdapter nfcAdapter;
    private SharedPreferences prefs;

    private LinearLayout root;
    private TextView statusText;
    private TextView balanceText;
    private TextView deltaText;
    private ScrollView page;
    private int limit = 20;
    private Button restoreButton;
    private TextView lastReadText;
    private TextView driveStatusText;
    private LinearLayout historyRows;
    private Button cardTab;
    private Button readingsTab;
    private Button nfcSettings;
    private List<String> lastCardHistory = new ArrayList<>();
    private boolean showReadings;
    private boolean scannedThisSession;

    private boolean dark = false;
    private int colorBg;
    private int colorText;
    private int colorAccent;
    private int colorSurface;
    private int colorTint;
    private int colorSub;

    private String lastIdmHex = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        dark = prefs.getBoolean(KEY_DARK, false);
        nfcAdapter = NfcAdapter.getDefaultAdapter(this);
        buildUi();
        refreshAll();
    }

    private void applyColors() {
        colorBg = dark ? 0xFF101C23 : 0xFFF4FDFC;
        colorText = dark ? 0xFFE6F0F4 : 0xFF091D46;
        colorAccent = dark ? 0xFF9DDDE8 : 0xFF007B76;
        colorSub = dark ? 0xFFBACBD3 : 0xFF49636F;
        colorSurface = dark ? 0xFF1B2B34 : Color.WHITE;
        colorTint = dark ? 0xFF25434D : 0xFFD8F8F3;

        getWindow().setStatusBarColor(colorBg);
        getWindow().setNavigationBarColor(colorBg);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    private TextView makeText(String text, float sizeSp, boolean bold, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setLineSpacing(dp(2), 1f);
        return view;
    }

    private Button makeButton(String label) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(10), dp(5), dp(10), dp(5));
        styleButton(button, false);
        return button;
    }

    private void styleButton(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? colorSurface : colorAccent);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(dark ? 0x33FFFFFF : 0x22075D70),
                rounded(selected ? colorAccent : colorTint, 12), null));
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private void add(LinearLayout parent, View view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(top);
        parent.addView(view, params);
    }

    private LinearLayout surface(int color, int padding) {
        LinearLayout layout = column();
        layout.setPadding(dp(padding), dp(padding), dp(padding), dp(padding));
        layout.setBackground(rounded(color, 20));
        return layout;
    }

    private void buildUi() {
        applyColors();
        root = column();
        root.setBackgroundColor(colorBg);
        root.setPadding(dp(16), dp(12), dp(16), dp(20));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_transit);
        header.addView(logo, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView title = makeText("ICOCAリーダー＋", 20, true, colorText);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        titleParams.leftMargin = dp(10);
        titleParams.rightMargin = dp(10);
        androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, titleParams);
        Button themeButton = makeButton(dark ? "☀" : "☾");
        themeButton.setTextSize(23);
        themeButton.setMinimumWidth(dp(48));
        themeButton.setContentDescription(dark ? "ライトモードに切り替え" : "ダークモードに切り替え");
        themeButton.setOnClickListener(view -> {
            dark = !dark;
            prefs.edit().putBoolean(KEY_DARK, dark).apply();
            buildUi();
            refreshAll();
        });
        header.addView(themeButton);
        add(root, header, 0);

        LinearLayout balance = surface(0xFF10465B, 20);
        statusText = makeText("", 15, true, colorText);
        statusText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusText.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.mint_waves, 0, 0, 0);
        statusText.setCompoundDrawableTintList(ColorStateList.valueOf(colorText));
        statusText.setCompoundDrawablePadding(dp(6));
        add(balance, statusText, 0);
        ((LinearLayout.LayoutParams) statusText.getLayoutParams()).rightMargin = dp(44);
        balance.setPadding(dp(18), dp(18), dp(18), dp(50));
        balanceText = makeText("未読み取り", 42, true, dark ? Color.WHITE : 0xFF082F50);
        balance.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                dark ? new int[]{0xFF134461, 0xFF096065}
                     : new int[]{0xFF8FF3F4, 0xFFCCFFEA}));
        balance.getBackground().setDither(true);
        ((GradientDrawable) balance.getBackground()).setCornerRadius(dp(22));
        balance.setBackground(new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{balance.getBackground(), getDrawable(R.drawable.mint_route)}));
        balance.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
            }
        });
        balance.setClipToOutline(true);
        balanceText.setSingleLine();
        balanceText.setAutoSizeTextTypeUniformWithConfiguration(18, 50, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        balanceText.setHeight(dp(72));
        add(balance, balanceText, 2);
        ((LinearLayout.LayoutParams) balanceText.getLayoutParams()).rightMargin = dp(54);
        deltaText = makeText("", 15, true, dark ? 0xFFAAFAE0 : 0xFF00534B);
        add(balance, deltaText, 0);
        ((LinearLayout.LayoutParams) deltaText.getLayoutParams()).rightMargin = dp(104);
        lastReadText = makeText("", 13, false, dark ? 0xFFD1E9F0 : 0xFF164660);
        add(balance, lastReadText, 2);
        ((LinearLayout.LayoutParams) lastReadText.getLayoutParams()).rightMargin = dp(110);
        add(root, balance, 14);

        nfcSettings = makeButton("NFC設定を開く");
        styleButton(nfcSettings, true);
        nfcSettings.setOnClickListener(view -> openNfcSettings());
        add(root, nfcSettings, 8);

        LinearLayout history = surface(colorSurface, 14);
        LinearLayout tabs = new LinearLayout(this);
        cardTab = makeButton("カード利用");
        readingsTab = makeButton("読み取り記録");
        LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        tabs.addView(cardTab, tabParams);
        LinearLayout.LayoutParams rightTab = new LinearLayout.LayoutParams(tabParams);
        rightTab.leftMargin = dp(6);
        tabs.addView(readingsTab, rightTab);
        cardTab.setContentDescription("カード利用履歴");
        readingsTab.setContentDescription("読み取り記録");
        cardTab.setOnClickListener(view -> {
            showReadings = false;
            renderHistory();
        });
        readingsTab.setOnClickListener(view -> {
            showReadings = true;
            renderHistory();
        });
        add(history, tabs, 0);
        historyRows = column();
        add(history, historyRows, 8);
        add(root, history, 14);

        LinearLayout storage = surface(colorSurface, 14);
        TextView storageTitle = makeText("記録の保存・共有", 17, true, colorText);
        androidx.core.view.ViewCompat.setAccessibilityHeading(storageTitle, true);
        add(storage, storageTitle, 0);
        driveStatusText = makeText("", 13, false, colorSub);
        add(storage, driveStatusText, 4);
        Button driveButton = makeButton("Driveの保存先を選ぶ");
        driveButton.setOnClickListener(view -> startCreateDocument());
        add(storage, driveButton, 10);
        Button shareButton = makeButton("記録をJSONで共有");
        shareButton.setOnClickListener(view -> shareJsonFile());
        add(storage, shareButton, 6);
        restoreButton = makeButton("以前の記録を復元");
        restoreButton.setOnClickListener(v -> startRestore());
        add(storage, restoreButton, 6);
        Button saveMenu = makeButton("保存・共有");
        saveMenu.setTextSize(18);
        saveMenu.setTextColor(colorText);
        saveMenu.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.mint_cloud_save, 0, 0, 0);
        saveMenu.setCompoundDrawableTintList(ColorStateList.valueOf(colorText));
        saveMenu.setMinimumHeight(dp(56));
        saveMenu.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22004655),
                rounded(dark ? colorTint : 0xFF93EFE5, 16), null));
        storage.setVisibility(loadReadings().length() == 0 ? View.VISIBLE : View.GONE);
        saveMenu.setOnClickListener(v -> {
            boolean open = storage.getVisibility() != View.VISIBLE;
            storage.setVisibility(open ? View.VISIBLE : View.GONE);
            if (open) page.post(() -> page.smoothScrollTo(0, saveMenu.getTop()));
        });
        add(root, saveMenu, 12);
        add(root, storage, 8);

        TextView version = makeText("バージョン " + BuildConfig.VERSION_NAME, 13, false, colorSub);
        version.setGravity(Gravity.CENTER);
        add(root, version, 16);

        ScrollView scroll = page = new ScrollView(this);
        scroll.setBackgroundColor(colorBg);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void openNfcSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));
        } catch (android.content.ActivityNotFoundException unavailable) {
            startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
        }
    }

    private void refreshNfcStatus() {
        boolean disabled = nfcAdapter != null && !nfcAdapter.isEnabled();
        nfcSettings.setVisibility(disabled ? View.VISIBLE : View.GONE);
        if (nfcAdapter == null) {
            statusText.setText("この端末はNFCに対応していません");
        } else if (disabled) {
            statusText.setText("読み取りにはNFCをオンにしてください");
        } else {
            statusText.setText("カードを背面にかざす");
        }
    }

    private void refreshAll() {
        refreshNfcStatus();
        JSONArray saved = loadReadings();
        JSONObject latest = saved.optJSONObject(0);
        restoreButton.setVisibility(latest == null ? View.VISIBLE : View.GONE);
        deltaText.setVisibility(View.GONE);
        if (latest != null) {
            String id = latest.optString("idm");
            for (int i = 1; !id.isEmpty() && i < saved.length(); i++) {
                JSONObject older = saved.optJSONObject(i);
                if (older == null || !id.equals(older.optString("idm"))) continue;
                int delta = latest.optInt("balance") - older.optInt("balance");
                deltaText.setText(delta == 0 ? "前回と同じ残高" : "前回比  " + (delta > 0 ? "+" : "") + yen(delta));
                deltaText.setVisibility(View.VISIBLE);
                break;
            }
        }
        balanceText.setText(latest == null ? "未読み取り" : yen(latest.optInt("balance", 0)));
        lastReadText.setVisibility(latest == null ? View.GONE : View.VISIBLE);
        if (latest != null) {
            String id = latest.optString("idm");
            lastReadText.setText(displayTime(latest.optString("readAt", ""))
                    + (id.length() < 4 ? "" : "   •••• " + id.substring(id.length() - 4)));
        }
        renderHistory();

        String uri = prefs.getString(KEY_DRIVE_URI, "");
        driveStatusText.setText(uri == null || uri.isEmpty()
                ? "Drive自動保存：未設定"
                : prefs.getString("backup_state", "自動保存先を設定済み"));
    }

    private void renderHistory() {
        styleButton(cardTab, !showReadings);
        styleButton(readingsTab, showReadings);
        historyRows.removeAllViews();
        if (!showReadings) {
            if (lastCardHistory.isEmpty()) {
                addEmptyHistory(scannedThisSession
                        ? "表示できる利用履歴はありません"
                        : "カードをかざすと直近の利用履歴を表示します");
            } else {
                for (String line : lastCardHistory) {
                    String[] fields = line.split("　", 3);
                    addHistoryRow(fields[0].substring(5) + "  " + fields[1], fields[2]);
                }
            }
            return;
        }

        JSONArray readings = loadReadings();
        for (int i = 0; i < Math.min(limit, readings.length()); i++) {
            JSONObject record = readings.optJSONObject(i);
            if (record == null) continue;
            int balance = record.optInt("balance", 0);
            String id = record.optString("idm");
            JSONObject previous = null;
            for (int k = i + 1; !id.isEmpty() && k < readings.length(); k++) {
                JSONObject candidate = readings.optJSONObject(k);
                if (candidate != null && id.equals(candidate.optString("idm"))) {
                    previous = candidate;
                    break;
                }
            }
            int difference = previous == null ? 0 : balance - previous.optInt("balance", balance);
            String detail = yen(balance);
            if (difference != 0) {
                detail += "  （前回比 " + (difference > 0 ? "+" : "") + yen(difference) + "）";
            }
            addHistoryRow(displayTime(record.optString("readAt", ""))
                    + (id.length() < 4 ? "" : "   •••• " + id.substring(id.length() - 4)), detail);
        }
        if (limit < readings.length()) {
            Button more = makeButton("さらに表示");
            more.setOnClickListener(v -> {
                limit += 20;
                renderHistory();
            });
            add(historyRows, more, 8);
        }
        if (historyRows.getChildCount() == 0) addEmptyHistory("まだ読み取り記録がありません");
    }

    private void addEmptyHistory(String message) {
        TextView empty = makeText(message, 14, false, colorSub);
        empty.setPadding(dp(2), dp(8), dp(2), dp(8));
        add(historyRows, empty, 0);
    }

    private void addHistoryRow(String label, String amount) {
        if (historyRows.getChildCount() > 0) {
            View divider = new View(this);
            divider.setBackgroundColor(colorTint);
            historyRows.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        }
        LinearLayout row = column();
        row.setPadding(dp(2), dp(8), dp(2), dp(8));
        TextView info = makeText(label, 14, true, colorText);
        TextView value = makeText(amount, 16, true, colorText);
        if (!showReadings) {
            int icon = label.contains("運賃") || label.contains("バス") ? R.drawable.mint_ride
                    : label.contains("物販") ? R.drawable.mint_shop : R.drawable.mint_pass;
            info.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
            info.setCompoundDrawableTintList(ColorStateList.valueOf(colorAccent));
            info.setCompoundDrawablePadding(dp(8));
        }
        if (!showReadings && getResources().getConfiguration().screenWidthDp >= 350
                && getResources().getConfiguration().fontScale <= 1.15f) {
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(52));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(value);
        } else {
            add(row, info, 0);
            add(row, value, 2);
        }
        add(historyRows, row, 0);
    }

    private String yen(int amount) {
        return String.format(Locale.JAPAN, "%,d円", amount);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshNfcStatus();
        if (nfcAdapter != null) {
            Bundle opts = new Bundle();
            opts.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250);
            nfcAdapter.enableReaderMode(this, this,
                    NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, opts);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (nfcAdapter != null) nfcAdapter.disableReaderMode(this);
    }

    @Override
    public void onTagDiscovered(Tag tag) {
        NfcF nfcF = NfcF.get(tag);
        if (nfcF == null) {
            runOnUiThread(() -> Toast.makeText(this, "FeliCaカードではありませんでした", Toast.LENGTH_SHORT).show());
            return;
        }
        try {
            runOnUiThread(() -> statusText.setText("読み取り中　そのままお待ちください"));
            nfcF.connect();
            byte[] idm = tag.getId();
            String cardId = toHex(idm);

            byte[] balanceBlock = readBlocks(nfcF, idm, SERVICE_BALANCE, new int[]{0});
            if (balanceBlock == null || balanceBlock.length < 16) {
                throw new Exception("残高ブロックを読めませんでした");
            }
            int balance = (balanceBlock[11] & 0xFF) | ((balanceBlock[12] & 0xFF) << 8);

            List<String> cardHist = new ArrayList<>();
            try {
                byte[][] histBlocks = readBlocksMulti(nfcF, idm, SERVICE_HISTORY,
                        new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 9});
                if (histBlocks != null) {
                    for (byte[] b : histBlocks) {
                        String line = parseHistoryBlock(b);
                        if (line != null) cardHist.add(line);
                    }
                }
            } catch (Exception ignored) {
            }
            nfcF.close();
            runOnUiThread(() -> onReadingSuccess(balance, cardHist, cardId));
        } catch (Exception e) {
            try { nfcF.close(); } catch (Exception ignored) {}
            runOnUiThread(() -> {
                statusText.setText("読み取り失敗　カードを離して再度かざしてください");
                page.scrollTo(0, 0);
            });
        }
    }

    private void onReadingSuccess(int balance, List<String> cardHist, String cardId) {
        lastIdmHex = cardId;
        Vibrator vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vib != null) vib.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE));

        JSONArray readings = loadReadings();
        boolean duplicate = false;
        if (readings.length() > 0) {
            JSONObject latest = readings.optJSONObject(0);
            long prevMs = latest.optLong("readAtMs", 0);
            if (cardId.equals(latest.optString("idm")) && latest.optInt("balance", -1) == balance
                    && System.currentTimeMillis() - prevMs < 60_000) {
                duplicate = true;
            }
        }
        if (!duplicate) {
            JSONObject rec = new JSONObject();
            try {
                rec.put("id", UUID.randomUUID().toString());
                rec.put("readAt", isoNow());
                rec.put("readAtMs", System.currentTimeMillis());
                rec.put("balance", balance);
                rec.put("source", "nfc");
                rec.put("idm", lastIdmHex);
            } catch (Exception ignored) {}
            JSONArray next = new JSONArray();
            next.put(rec);
            for (int i = 0; i < readings.length(); i++) next.put(readings.optJSONObject(i));
            saveReadings(next);
            writeDriveFileIfSet();
        }
        lastCardHistory = cardHist;
        scannedThisSession = true;
        refreshAll();
        page.scrollTo(0, 0);
        statusText.setText("読み取り完了　カードを離してください");
        statusText.postDelayed(this::refreshNfcStatus, 3000);
        Toast.makeText(this, duplicate ? "同じ残高のため記録は追加しませんでした"
                : "記録しました", Toast.LENGTH_SHORT).show();
    }

    private String parseHistoryBlock(byte[] b) {
        if (b == null || b.length < 16) return null;
        boolean allZero = true;
        for (byte v : b) if (v != 0) { allZero = false; break; }
        if (allZero) return null;
        int dateVal = ((b[4] & 0xFF) << 8) | (b[5] & 0xFF);
        int year = 2000 + ((dateVal >> 9) & 0x7F);
        int month = (dateVal >> 5) & 0x0F;
        int day = dateVal & 0x1F;
        int process = b[1] & 0xFF;
        int balanceAfter = (b[10] & 0xFF) | ((b[11] & 0xFF) << 8);
        if (month < 1 || month > 12 || day < 1 || day > 31) return null;
        return String.format(Locale.JAPAN, "%04d/%02d/%02d　%s　残高 %,d円",
                year, month, day, processLabel(process), balanceAfter);
    }

    private String processLabel(int code) {
        switch (code) {
            case 1: return "運賃支払い";
            case 2: return "チャージ";
            case 3: return "券売機";
            case 5: return "精算";
            case 6: return "窓口";
            case 7: return "新規発行";
            case 8: return "控除";
            case 13: return "バス";
            case 15: return "バス";
            case 16: return "再発行";
            case 17: return "支払い";
            case 19: return "入金";
            case 70: return "物販";
            case 72: return "特典チャージ";
            default: return "利用・種別" + code;
        }
    }

    private byte[] readBlocks(NfcF nfcF, byte[] idm, int serviceCode, int[] blocks) throws Exception {
        byte[][] multi = readBlocksMulti(nfcF, idm, serviceCode, blocks);
        return multi == null || multi.length == 0 ? null : multi[0];
    }

    private byte[][] readBlocksMulti(NfcF nfcF, byte[] idm, int serviceCode, int[] blocks) throws Exception {
        ByteArrayOutputStream cmd = new ByteArrayOutputStream();
        cmd.write(0);
        cmd.write(0x06);
        cmd.write(idm, 0, 8);
        cmd.write(1);
        cmd.write(serviceCode & 0xFF);
        cmd.write((serviceCode >> 8) & 0xFF);
        cmd.write(blocks.length);
        for (int block : blocks) {
            cmd.write(0x80);
            cmd.write(block & 0xFF);
        }
        byte[] raw = cmd.toByteArray();
        raw[0] = (byte) raw.length;
        byte[] resp = nfcF.transceive(raw);
        if (resp == null || resp.length < 13) return null;
        if ((resp[1] & 0xFF) != 0x07) return null;
        if (resp[10] != 0 || resp[11] != 0) return null;
        int numBlocks = resp[12] & 0xFF;
        byte[][] out = new byte[numBlocks][16];
        for (int i = 0; i < numBlocks; i++) {
            int start = 13 + i * 16;
            if (start + 16 > resp.length) return null;
            System.arraycopy(resp, start, out[i], 0, 16);
        }
        return out;
    }

    private JSONArray loadReadings() {
        String s = prefs.getString(KEY_READINGS, "[]");
        try {
            return new JSONArray(s == null ? "[]" : s);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveReadings(JSONArray arr) {
        prefs.edit().putString(KEY_READINGS, arr.toString()).apply();
    }

    private String buildJson() {
        try {
            JSONObject rootObj = new JSONObject();
            rootObj.put("app", "icoca-reader");
            rootObj.put("version", 1);
            rootObj.put("exportedAt", isoNow());
            JSONObject card = new JSONObject();
            card.put("type", "ICOCA");
            card.put("idm", lastIdmHex);
            rootObj.put("card", card);
            rootObj.put("readings", loadReadings());
            return rootObj.toString(2);
        } catch (Exception e) {
            return "{}";
        }
    }

    private void startCreateDocument() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "icoca_records.json");
        try {
            startActivityForResult(intent, REQ_CREATE_DOC);
        } catch (Exception e) {
            Toast.makeText(this, "保存先を選ぶ画面を開けませんでした", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1002 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            restore(data.getData());
            return;
        }
        if (requestCode == REQ_CREATE_DOC && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {}
            prefs.edit().putString(KEY_DRIVE_URI, uri.toString()).remove("backup_state").apply();
            writeDriveFileIfSet();
            refreshAll();
            
        }
    }

    private void writeDriveFileIfSet() {
        String uriStr = prefs.getString(KEY_DRIVE_URI, "");
        if (uriStr == null || uriStr.isEmpty()) return;
        Uri uri = Uri.parse(uriStr);
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new Exception("no stream");
            out.write(buildJson().getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (Exception e) {
            prefs.edit().putString("backup_state", "保存失敗　保存先を選び直してください").apply();
            Toast.makeText(this, "連携ファイルへ書き込めませんでした。設定から選び直してください",
                    Toast.LENGTH_LONG).show();
            return;
        }
        prefs.edit().putString("backup_state", "ファイル保存済み  " + displayTime(isoNow())).apply();
    }

    private void shareJsonFile() {
        try {
            File dir = new File(getCacheDir(), "exports");
            if (!dir.exists()) dir.mkdirs();
            File file = new File(dir, "icoca_records.json");
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(buildJson().getBytes(StandardCharsets.UTF_8));
            }
            Uri uri = FileProvider.getUriForFile(this,
                    getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "記録ファイルの送り先"));
        } catch (Exception e) {
            Toast.makeText(this, "共有ファイルを作れませんでした", Toast.LENGTH_LONG).show();
        }
    }

    private void startRestore() {
        if (loadReadings().length() > 0) {
            Toast.makeText(this, "復元は記録がない端末で利用できます", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        try {
            startActivityForResult(intent, 1002);
        } catch (android.content.ActivityNotFoundException unavailable) {
            Toast.makeText(this, "ファイル選択を開けませんでした", Toast.LENGTH_LONG).show();
        }
    }

    private void restore(Uri uri) {
        if (loadReadings().length() > 0) {
            Toast.makeText(this, "復元は記録がない端末で利用できます", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            byte[] bytes;
            try (java.io.InputStream input = getContentResolver().openInputStream(uri);
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                if (input == null) throw new java.io.IOException();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > 10 * 1024 * 1024) throw new java.io.IOException();
                    output.write(buffer, 0, count);
                }
                bytes = output.toByteArray();
            }
            JSONObject backup = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            if (!"icoca-reader".equals(backup.optString("app"))) throw new IllegalArgumentException();
            JSONArray records = backup.getJSONArray("readings");
            if (records.length() == 0) {
                Toast.makeText(this, "復元する記録がありません", Toast.LENGTH_LONG).show();
                return;
            }
            java.util.HashSet<String> ids = new java.util.HashSet<>();
            java.util.ArrayList<JSONObject> validated = new java.util.ArrayList<>();
            for (int i = 0; i < records.length(); i++) {
                JSONObject record = records.getJSONObject(i);
                String id = record.getString("id");
                String readAt = record.getString("readAt");
                Object balanceValue = record.get("balance");
                if (!(balanceValue instanceof Number)) throw new IllegalArgumentException();
                double amount = ((Number) balanceValue).doubleValue();
                if (amount < 0 || amount > 65535 || amount != Math.floor(amount)) throw new IllegalArgumentException();
                if (id.isEmpty() || !ids.add(id) || !"nfc".equals(record.getString("source"))) throw new IllegalArgumentException();
                String idm = record.getString("idm");
                if (!idm.matches("[0-9A-Fa-f]{16}")) throw new IllegalArgumentException();
                long timestamp = java.time.OffsetDateTime.parse(readAt).toInstant().toEpochMilli();
                JSONObject clean = new JSONObject();
                clean.put("id", id);
                clean.put("readAt", readAt);
                clean.put("readAtMs", timestamp);
                clean.put("balance", (int) amount);
                clean.put("source", "nfc");
                clean.put("idm", idm);
                validated.add(clean);
            }
            validated.sort((left, right) -> Long.compare(right.optLong("readAtMs"), left.optLong("readAtMs")));
            JSONArray restored = new JSONArray();
            for (JSONObject record : validated) restored.put(record);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("読み取り記録を復元")
                    .setMessage(restored.length() + "件の記録をこの端末に保存します。")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("復元する", (dialog, which) -> {
                        if (loadReadings().length() > 0) {
                            Toast.makeText(this, "記録が追加されたため復元を中止しました", Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!prefs.edit().putString(KEY_READINGS, restored.toString()).commit()) {
                            Toast.makeText(this, "記録を保存できませんでした", Toast.LENGTH_LONG).show();
                            return;
                        }
                        showReadings = true;
                        refreshAll();
                        page.scrollTo(0, 0);
                        Toast.makeText(this, "記録を復元しました", Toast.LENGTH_SHORT).show();
                    }).show();
        } catch (Exception invalid) {
            Toast.makeText(this, "ICOCAリーダーの有効な記録ファイルを選んでください", Toast.LENGTH_LONG).show();
        }
    }

    private String isoNow() {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.JAPAN);
        fmt.setTimeZone(TimeZone.getTimeZone("Asia/Tokyo"));
        return fmt.format(new Date());
    }

    private String displayTime(String iso) {
        if (iso == null || iso.length() < 16) return iso == null ? "" : iso;
        return iso.substring(0, 10) + " " + iso.substring(11, 16);
    }

    private String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format(Locale.US, "%02X", b & 0xFF));
        return sb.toString();
    }
}
