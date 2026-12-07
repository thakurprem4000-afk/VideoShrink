package com.prem.videoshrink;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.TypedValue;
import android.view.Surface;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * VideoShrink — PureStatus-style video compressor.
 * Picks a video, transcodes it to H.265 (HEVC, falls back to H.264)
 * with MediaCodec + MediaMuxer. No external libraries.
 */
public class MainActivity extends Activity {

    private static final int REQ_PICK_VIDEO = 101;

    // ASLI IDS SE BADLO — AdMob account se (ye sirf Google ke TEST ids hain)
    private static final String ADMOB_APP_ID = "ca-app-pub-3940256099942544~3347511713";
    private static final String BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/6300978111";
    private static final String INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712";
    private static final String PRODUCT_ID_ADFREE = "adfree_monthly";
    private static final String PREFS_NAME = "videoshrink_prefs";
    private static final String PREF_ADFREE = "adfree";

    private TextView infoText;
    private TextView statusText;
    private TextView resultText;
    private ProgressBar progressBar;
    private Button pickButton;
    private Button compressButton;
    private Button cancelButton;
    private Button viewButton;
    private Button shareButton;
    private Button whatsappButton;
    private Button instagramButton;
    private AdView adView;
    private TextView adFreeLabel;
    private Button subscribeButton;
    private TextView subscribeNote;
    private RadioGroup qualityGroup;
    private RadioButton highRadio;
    private RadioButton mediumRadio;
    private RadioButton smallRadio;
    private CheckBox downscaleCheck;

    private Uri pickedUri;
    private String pickedName = "";
    private long pickedSize = 0;
    private int srcWidth = 0;
    private int srcHeight = 0;
    private long durationUs = 0;

    private TranscodeWorker worker;
    private Uri outputUri;
    private long outputSize = 0;

    private InterstitialAd interstitialAd;
    private BillingClient billingClient;
    private ProductDetails adFreeProduct;
    private boolean isAdFree = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        isAdFree = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getBoolean(PREF_ADFREE, false);
        buildUi();
        setupAds();
        setupBilling();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adView != null) adView.resume();
    }

    @Override
    protected void onPause() {
        if (adView != null) adView.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (adView != null) adView.destroy();
        if (billingClient != null) billingClient.endConnection();
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("VideoShrink");
        title.setTextSize(30);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Size kam, quality same (H.265)");
        sub.setTextSize(16);
        sub.setPadding(0, 0, 0, dp(16));
        root.addView(sub);

        pickButton = new Button(this);
        pickButton.setText("Video Chuno");
        pickButton.setOnClickListener(v -> pickVideo());
        root.addView(pickButton);

        infoText = new TextView(this);
        infoText.setText("Abhi tak koi video nahi chuni");
        infoText.setPadding(0, dp(12), 0, dp(12));
        root.addView(infoText);

        TextView qLabel = new TextView(this);
        qLabel.setText("Quality chuno:");
        qLabel.setTypeface(null, Typeface.BOLD);
        root.addView(qLabel);

        qualityGroup = new RadioGroup(this);
        highRadio = new RadioButton(this);
        highRadio.setText("High — dikhne me same");
        highRadio.setChecked(true);
        mediumRadio = new RadioButton(this);
        mediumRadio.setText("Medium");
        smallRadio = new RadioButton(this);
        smallRadio.setText("Small — sabse chhoti file");
        qualityGroup.addView(highRadio);
        qualityGroup.addView(mediumRadio);
        qualityGroup.addView(smallRadio);
        root.addView(qualityGroup);

        downscaleCheck = new CheckBox(this);
        downscaleCheck.setText("4K video ho to 1080p me badlo");
        downscaleCheck.setPadding(0, dp(8), 0, dp(8));
        root.addView(downscaleCheck);

        compressButton = new Button(this);
        compressButton.setText("Compress Karo");
        compressButton.setEnabled(false);
        compressButton.setOnClickListener(v -> startCompress());
        root.addView(compressButton);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        progressBar.setPadding(0, dp(12), 0, 0);
        root.addView(progressBar);

        statusText = new TextView(this);
        statusText.setPadding(0, dp(8), 0, 0);
        root.addView(statusText);

        cancelButton = new Button(this);
        cancelButton.setText("Cancel");
        cancelButton.setVisibility(View.GONE);
        cancelButton.setOnClickListener(v -> {
            if (worker != null) worker.cancel();
        });
        root.addView(cancelButton);

        resultText = new TextView(this);
        resultText.setPadding(0, dp(12), 0, 0);
        resultText.setTypeface(null, Typeface.BOLD);
        root.addView(resultText);

        viewButton = new Button(this);
        viewButton.setText("Video Dekho");
        viewButton.setVisibility(View.GONE);
        viewButton.setOnClickListener(v -> viewOutput());
        root.addView(viewButton);

        shareButton = new Button(this);
        shareButton.setText("Share Karo");
        shareButton.setVisibility(View.GONE);
        shareButton.setOnClickListener(v -> shareOutput());
        root.addView(shareButton);

        whatsappButton = new Button(this);
        whatsappButton.setText("WhatsApp par Share karo");
        whatsappButton.setVisibility(View.GONE);
        whatsappButton.setOnClickListener(v -> shareToApp("com.whatsapp",
                "WhatsApp install nahi hai"));
        root.addView(whatsappButton);

        instagramButton = new Button(this);
        instagramButton.setText("Instagram par Share karo");
        instagramButton.setVisibility(View.GONE);
        instagramButton.setOnClickListener(v -> shareToApp("com.instagram.android",
                "Instagram install nahi hai"));
        root.addView(instagramButton);

        adFreeLabel = new TextView(this);
        adFreeLabel.setText("AD-FREE ✓");
        adFreeLabel.setTypeface(null, Typeface.BOLD);
        adFreeLabel.setGravity(android.view.Gravity.CENTER);
        adFreeLabel.setPadding(0, dp(16), 0, 0);
        adFreeLabel.setVisibility(isAdFree ? View.VISIBLE : View.GONE);
        root.addView(adFreeLabel);

        adView = new AdView(this);
        adView.setAdUnitId(BANNER_AD_UNIT_ID);
        adView.setAdSize(AdSize.BANNER);
        adView.setVisibility(isAdFree ? View.GONE : View.VISIBLE);
        root.addView(adView);

        subscribeButton = new Button(this);
        subscribeButton.setText("Ad-Free Lo — ₹10/month");
        subscribeButton.setVisibility(View.GONE);
        subscribeButton.setOnClickListener(v -> buyAdFree());
        root.addView(subscribeButton);

        subscribeNote = new TextView(this);
        subscribeNote.setGravity(android.view.Gravity.CENTER);
        subscribeNote.setPadding(0, dp(4), 0, 0);
        root.addView(subscribeNote);

        TextView footer = new TextView(this);
        footer.setText(getString(R.string.made_by));
        footer.setTextSize(13);
        footer.setGravity(android.view.Gravity.CENTER);
        footer.setPadding(0, dp(24), 0, 0);
        root.addView(footer);

        setContentView(scroll);
    }

    private void pickVideo() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        startActivityForResult(intent, REQ_PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_VIDEO || resultCode != RESULT_OK || data == null
                || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        pickedUri = uri;
        pickedName = "";
        pickedSize = 0;
        srcWidth = 0;
        srcHeight = 0;
        durationUs = 0;

        Cursor c = null;
        try {
            c = getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int si = c.getColumnIndex(OpenableColumns.SIZE);
                if (ni >= 0) pickedName = c.getString(ni);
                if (si >= 0) pickedSize = c.getLong(si);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }

        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(this, uri);
            String w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (w != null) srcWidth = Integer.parseInt(w);
            if (h != null) srcHeight = Integer.parseInt(h);
            if (d != null) durationUs = Long.parseLong(d) * 1000L;
        } catch (Exception ignored) {
        } finally {
            try {
                r.release();
            } catch (Exception ignored) {
            }
        }

        if (pickedName == null || pickedName.isEmpty()) pickedName = "video.mp4";
        updateInfoText();
        compressButton.setEnabled(true);
        resultText.setText("");
        statusText.setText("");
    }

    private void updateInfoText() {
        StringBuilder sb = new StringBuilder();
        sb.append("File: ").append(pickedName).append("\n");
        sb.append("Size: ").append(formatSize(pickedSize)).append("\n");
        if (srcWidth > 0 && srcHeight > 0) {
            sb.append("Resolution: ").append(srcWidth).append("x").append(srcHeight).append("\n");
        }
        if (durationUs > 0) {
            sb.append("Duration: ").append(formatDuration(durationUs));
        }
        infoText.setText(sb.toString());
    }

    private void startCompress() {
        if (pickedUri == null) {
            Toast.makeText(this, "Pehle video chuno", Toast.LENGTH_SHORT).show();
            return;
        }
        double factor = 0.50;
        if (mediumRadio.isChecked()) factor = 0.35;
        else if (smallRadio.isChecked()) factor = 0.22;

        String outName = baseName(pickedName) + "_small.mp4";
        worker = new TranscodeWorker(this, pickedUri, outName, factor,
                downscaleCheck.isChecked(), pickedSize, durationUs);
        Thread t = new Thread(worker);
        t.start();

        compressButton.setEnabled(false);
        pickButton.setEnabled(false);
        cancelButton.setVisibility(View.VISIBLE);
        viewButton.setVisibility(View.GONE);
        shareButton.setVisibility(View.GONE);
        whatsappButton.setVisibility(View.GONE);
        instagramButton.setVisibility(View.GONE);
        progressBar.setVisibility(View.VISIBLE);
        progressBar.setProgress(0);
        statusText.setText("Shuru ho raha hai...");
        resultText.setText("");
        if (interstitialAd == null) loadInterstitial();
    }

    private void viewOutput() {
        if (outputUri == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(outputUri, "video/mp4");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Video kholo"));
        } catch (Exception e) {
            Toast.makeText(this, "Video player nahi khula", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareOutput() {
        if (outputUri == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("video/mp4");
            intent.putExtra(Intent.EXTRA_STREAM, outputUri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Video share karo"));
        } catch (Exception e) {
            Toast.makeText(this, "Share nahi ho paya", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareToApp(String packageName, String notInstalledMsg) {
        if (outputUri == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("video/mp4");
            intent.putExtra(Intent.EXTRA_STREAM, outputUri);
            intent.setPackage(packageName);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, notInstalledMsg, Toast.LENGTH_SHORT).show();
            shareOutput();
        } catch (Exception e) {
            Toast.makeText(this, "Share nahi ho paya", Toast.LENGTH_SHORT).show();
        }
    }

    // ---- callbacks from the worker (always called on the UI thread) ----

    void onTranscodeProgress(int pct) {
        progressBar.setProgress(pct);
        statusText.setText("Compress ho rahi hai... " + pct + "%");
    }

    void onTranscodeStatus(String msg) {
        statusText.setText(msg);
    }

    void onTranscodeDone(Uri uri, long newSize, String codec) {
        outputUri = uri;
        outputSize = newSize;
        progressBar.setProgress(100);
        progressBar.setVisibility(View.GONE);
        cancelButton.setVisibility(View.GONE);
        compressButton.setEnabled(true);
        pickButton.setEnabled(true);
        int saved = 0;
        if (pickedSize > 0 && newSize >= 0) {
            saved = (int) Math.round((1.0 - (double) newSize / (double) pickedSize) * 100.0);
        }
        resultText.setText("Ho gaya! (" + codec + ")\nPehle: " + formatSize(pickedSize)
                + "  →  Ab: " + formatSize(newSize)
                + "\n" + saved + "% size bacha");
        statusText.setText("Movies/VideoShrink folder me save hui");
        viewButton.setVisibility(View.VISIBLE);
        shareButton.setVisibility(View.VISIBLE);
        whatsappButton.setVisibility(View.VISIBLE);
        instagramButton.setVisibility(View.VISIBLE);
        showInterstitialIfReady();
    }

    void onTranscodeError(String msg) {
        progressBar.setVisibility(View.GONE);
        cancelButton.setVisibility(View.GONE);
        compressButton.setEnabled(true);
        pickButton.setEnabled(true);
        statusText.setText("Error: " + msg);
        Toast.makeText(this, "Error: " + msg, Toast.LENGTH_LONG).show();
    }

    void onTranscodeCancelled() {
        progressBar.setVisibility(View.GONE);
        cancelButton.setVisibility(View.GONE);
        compressButton.setEnabled(true);
        pickButton.setEnabled(true);
        statusText.setText("Cancel kar diya");
        Toast.makeText(this, "Cancel kar diya", Toast.LENGTH_SHORT).show();
    }

    // =====================================================================
    // Ads (AdMob) + Ad-Free subscription (Google Play Billing)
    // =====================================================================

    private void setupAds() {
        try {
            MobileAds.initialize(this, status -> {
            });
            if (!isAdFree) {
                adView.loadAd(new AdRequest.Builder().build());
                loadInterstitial();
            }
        } catch (Exception ignored) {
        }
    }

    private void loadInterstitial() {
        if (isAdFree) return;
        try {
            AdRequest request = new AdRequest.Builder().build();
            InterstitialAd.load(this, INTERSTITIAL_AD_UNIT_ID, request,
                    new InterstitialLoadCallback(this));
        } catch (Exception ignored) {
        }
    }

    private void showInterstitialIfReady() {
        if (isAdFree) return;
        try {
            if (interstitialAd != null) {
                InterstitialAd ad = interstitialAd;
                interstitialAd = null;
                ad.setFullScreenContentCallback(new InterstitialShowCallback(this));
                ad.show(this);
            }
        } catch (Exception ignored) {
        }
    }

    private void setupBilling() {
        try {
            billingClient = BillingClient.newBuilder(this)
                    .setListener((billingResult, purchases) -> handlePurchases(purchases))
                    .enablePendingPurchases(PendingPurchasesParams.newBuilder()
                            .enableOneTimeProducts().build())
                    .build();
            billingClient.startConnection(new BillingStateListener(this));
        } catch (Exception e) {
            showSubscribeUnavailable();
        }
    }

    private void queryAdFreeProduct() {
        if (billingClient == null) return;
        try {
            List<QueryProductDetailsParams.Product> products = new ArrayList<>();
            products.add(QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(PRODUCT_ID_ADFREE)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build());
            QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                    .setProductList(products).build();
            billingClient.queryProductDetailsAsync(params, (billingResult, productDetailsList) -> {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
                        && productDetailsList != null && !productDetailsList.isEmpty()) {
                    adFreeProduct = productDetailsList.get(0);
                    if (!isAdFree) subscribeButton.setVisibility(View.VISIBLE);
                } else {
                    showSubscribeUnavailable();
                }
            });
        } catch (Exception e) {
            showSubscribeUnavailable();
        }
    }

    private void checkExistingPurchases() {
        if (billingClient == null) return;
        try {
            billingClient.queryPurchasesAsync(
                    QueryPurchasesParams.newBuilder()
                            .setProductType(BillingClient.ProductType.SUBS).build(),
                    (billingResult, purchases) -> {
                        if (billingResult.getResponseCode()
                                == BillingClient.BillingResponseCode.OK) {
                            handlePurchases(purchases);
                        }
                    });
        } catch (Exception ignored) {
        }
    }

    private void handlePurchases(List<Purchase> purchases) {
        if (purchases == null) return;
        for (Purchase p : purchases) {
            if (p.getProducts().contains(PRODUCT_ID_ADFREE)
                    && p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                if (!p.isAcknowledged() && billingClient != null) {
                    try {
                        AcknowledgePurchaseParams params = AcknowledgePurchaseParams.newBuilder()
                                .setPurchaseToken(p.getPurchaseToken()).build();
                        billingClient.acknowledgePurchase(params, result -> {
                        });
                    } catch (Exception ignored) {
                    }
                }
                setAdFree(true);
            }
        }
    }

    private void buyAdFree() {
        if (billingClient == null || adFreeProduct == null) {
            Toast.makeText(this, "Ad-free abhi uplabdh nahi hai", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            List<BillingFlowParams.ProductDetailsParams> list = new ArrayList<>();
            list.add(BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(adFreeProduct)
                    .setOfferToken(adFreeProduct.getSubscriptionOfferDetails().get(0)
                            .getOfferToken())
                    .build());
            BillingFlowParams params = BillingFlowParams.newBuilder()
                    .setProductDetailsParamsList(list).build();
            billingClient.launchBillingFlow(this, params);
        } catch (Exception e) {
            Toast.makeText(this, "Kharidari shuru nahi ho payi", Toast.LENGTH_SHORT).show();
        }
    }

    private void setAdFree(boolean value) {
        isAdFree = value;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putBoolean(PREF_ADFREE, value).apply();
        runOnUiThread(() -> {
            if (value) {
                if (adView != null) adView.setVisibility(View.GONE);
                if (subscribeButton != null) subscribeButton.setVisibility(View.GONE);
                if (subscribeNote != null) subscribeNote.setText("");
                if (adFreeLabel != null) adFreeLabel.setVisibility(View.VISIBLE);
                interstitialAd = null;
            }
        });
    }

    private void showSubscribeUnavailable() {
        runOnUiThread(() -> {
            if (!isAdFree) {
                if (subscribeButton != null) subscribeButton.setVisibility(View.GONE);
                if (subscribeNote != null) subscribeNote.setText("Ad-free jald aayega");
            }
        });
    }

    // ---- static nested callbacks (no non-static inner classes: D8 lesson) ----

    private static class InterstitialLoadCallback extends InterstitialAdLoadCallback {
        private final WeakReference<MainActivity> activityRef;

        InterstitialLoadCallback(MainActivity activity) {
            activityRef = new WeakReference<>(activity);
        }

        @Override
        public void onAdLoaded(InterstitialAd ad) {
            MainActivity a = activityRef.get();
            if (a != null) a.interstitialAd = ad;
        }

        @Override
        public void onAdFailedToLoad(LoadAdError error) {
            MainActivity a = activityRef.get();
            if (a != null) a.interstitialAd = null;
        }
    }

    private static class InterstitialShowCallback extends FullScreenContentCallback {
        private final WeakReference<MainActivity> activityRef;

        InterstitialShowCallback(MainActivity activity) {
            activityRef = new WeakReference<>(activity);
        }

        @Override
        public void onAdDismissedFullScreenContent() {
            MainActivity a = activityRef.get();
            if (a != null) a.loadInterstitial();
        }

        @Override
        public void onAdFailedToShowFullScreenContent(AdError error) {
            MainActivity a = activityRef.get();
            if (a != null) a.loadInterstitial();
        }
    }

    private static class BillingStateListener implements BillingClientStateListener {
        private final WeakReference<MainActivity> activityRef;

        BillingStateListener(MainActivity activity) {
            activityRef = new WeakReference<>(activity);
        }

        @Override
        public void onBillingSetupFinished(BillingResult billingResult) {
            MainActivity a = activityRef.get();
            if (a == null) return;
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                a.queryAdFreeProduct();
                a.checkExistingPurchases();
            } else {
                a.showSubscribeUnavailable();
            }
        }

        @Override
        public void onBillingServiceDisconnected() {
            MainActivity a = activityRef.get();
            if (a != null) a.showSubscribeUnavailable();
        }
    }

    // ---- helpers ----

    static String formatSize(long bytes) {
        if (bytes < 0) return "?";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.0f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    static String formatDuration(long durationUs) {
        long sec = durationUs / 1000000L;
        return String.format("%02d:%02d", sec / 60, sec % 60);
    }

    static String baseName(String name) {
        if (name == null) return "video";
        int dot = name.lastIndexOf('.');
        String base = (dot > 0) ? name.substring(0, dot) : name;
        return base.replaceAll("[^A-Za-z0-9_\\-.]", "_");
    }

    // =====================================================================
    // Transcoder — static nested worker class (never a non-static inner
    // Thread/Runnable: JDK 21 javac + D8 crash on the phantom $1 class).
    // =====================================================================
    private static class TranscodeWorker implements Runnable {

        private final WeakReference<MainActivity> activityRef;
        private final ContentResolver resolver;
        private final Uri inputUri;
        private final String outputName;
        private final double factor;
        private final boolean downscale;
        private final long fileSize;
        private final long durationUs;

        private volatile boolean cancelled = false;
        private long lastProgressTime = 0;
        private int lastProgressPct = -1;

        TranscodeWorker(MainActivity activity, Uri inputUri, String outputName,
                        double factor, boolean downscale, long fileSize, long durationUs) {
            this.activityRef = new WeakReference<>(activity);
            this.resolver = activity.getApplicationContext().getContentResolver();
            this.inputUri = inputUri;
            this.outputName = outputName;
            this.factor = factor;
            this.downscale = downscale;
            this.fileSize = fileSize;
            this.durationUs = durationUs;
        }

        void cancel() {
            cancelled = true;
        }

        @Override
        public void run() {
            ParcelFileDescriptor inPfd = null;
            ParcelFileDescriptor outPfd = null;
            MediaExtractor vExt = null;
            MediaExtractor aExt = null;
            MediaCodec decoder = null;
            MediaCodec encoder = null;
            MediaMuxer muxer = null;
            Uri outUri = null;
            boolean muxerStarted = false;
            boolean muxerStopped = false;
            boolean success = false;
            String usedCodec = "H.264 (AVC)";

            try {
                inPfd = resolver.openFileDescriptor(inputUri, "r");
                if (inPfd == null) throw new IOException("Input file nahi khul rahi");

                vExt = new MediaExtractor();
                vExt.setDataSource(inPfd.getFileDescriptor());

                int vTrackIdx = -1;
                int aTrackIdx = -1;
                MediaFormat vFmt = null;
                MediaFormat aFmt = null;
                String vMime = null;
                String aMime = null;
                for (int i = 0; i < vExt.getTrackCount(); i++) {
                    MediaFormat f = vExt.getTrackFormat(i);
                    String mime = f.getString(MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    if (vTrackIdx < 0 && mime.startsWith("video/")) {
                        vTrackIdx = i;
                        vFmt = f;
                        vMime = mime;
                    } else if (aTrackIdx < 0 && mime.startsWith("audio/")) {
                        aTrackIdx = i;
                        aFmt = f;
                        aMime = mime;
                    }
                }
                if (vTrackIdx < 0 || vFmt == null || vMime == null) {
                    throw new IOException("Video track nahi mili");
                }

                int srcW = vFmt.getInteger(MediaFormat.KEY_WIDTH);
                int srcH = vFmt.getInteger(MediaFormat.KEY_HEIGHT);
                int rotation = 0;
                if (vFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                    rotation = vFmt.getInteger(MediaFormat.KEY_ROTATION);
                }
                int fps = 30;
                if (vFmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                    fps = vFmt.getInteger(MediaFormat.KEY_FRAME_RATE);
                    if (fps <= 0) fps = 30;
                    if (fps > 120) fps = 120;
                }
                long durUs = durationUs;
                if (durUs <= 0 && vFmt.containsKey(MediaFormat.KEY_DURATION)) {
                    durUs = vFmt.getLong(MediaFormat.KEY_DURATION);
                }
                long srcBitrate = -1;
                if (vFmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                    srcBitrate = vFmt.getInteger(MediaFormat.KEY_BIT_RATE);
                }
                if (srcBitrate <= 0 && durUs > 0 && fileSize > 0) {
                    srcBitrate = (long) (fileSize * 8.0 / (durUs / 1000000.0));
                }
                if (srcBitrate <= 0) srcBitrate = 8000000;

                // Target resolution (downscale only if asked and source is >1080p).
                int encW = srcW;
                int encH = srcH;
                if (downscale && Math.max(srcW, srcH) > 1080) {
                    double scale = 1080.0 / Math.max(srcW, srcH);
                    encW = (int) (srcW * scale) & ~1;
                    encH = (int) (srcH * scale) & ~1;
                    if (encW < 2) encW = 2;
                    if (encH < 2) encH = 2;
                }
                if (rotation == 90 || rotation == 270) {
                    int t = encW;
                    encW = encH;
                    encH = t;
                }
                encW &= ~1;
                encH &= ~1;

                // Target bitrate: source * factor, clamped by pixel count.
                long target = (long) (srcBitrate * factor);
                long pixels = (long) encW * (long) encH;
                double pScale = pixels / 2073600.0;
                if (pScale < 0.25) pScale = 0.25;
                if (pScale > 4.0) pScale = 4.0;
                long maxB = (long) (12000000 * pScale);
                long minB = (long) (1200000 * pScale);
                if (target < minB) target = minB;
                if (target > maxB) target = maxB;
                if (target > srcBitrate) target = srcBitrate;
                if (target < 50000) target = 50000;

                // ---- output file (MediaStore, pending while writing) ----
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Video.Media.DISPLAY_NAME, outputName);
                cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                cv.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/VideoShrink");
                cv.put(MediaStore.Video.Media.IS_PENDING, 1);
                outUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
                if (outUri == null) throw new IOException("Output file nahi ban payi");
                outPfd = resolver.openFileDescriptor(outUri, "w");
                if (outPfd == null) throw new IOException("Output file nahi khul rahi");
                muxer = new MediaMuxer(outPfd.getFileDescriptor(),
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                if (rotation != 0) muxer.setOrientationHint(rotation);

                // ---- audio passthrough (AAC / MP3 only) ----
                boolean audioOk = false;
                int muxAudioTrack = -1;
                if (aTrackIdx >= 0 && aFmt != null && aMime != null
                        && ("audio/mp4a-latm".equalsIgnoreCase(aMime)
                        || "audio/mpeg".equalsIgnoreCase(aMime))) {
                    aExt = new MediaExtractor();
                    aExt.setDataSource(inPfd.getFileDescriptor());
                    aExt.selectTrack(aTrackIdx);
                    muxAudioTrack = muxer.addTrack(aFmt);
                    audioOk = true;
                }
                boolean audioDone = !audioOk;

                // ---- encoder (HEVC preferred, H.264 fallback) ----
                String encMime = hasEncoder("video/hevc") ? "video/hevc" : "video/avc";
                if (encMime.equals("video/avc")) {
                    postStatus("HEVC support nahi hai, H.264 use kar raha hoon");
                }
                try {
                    encoder = createEncoder(encMime, encW, encH, target, fps);
                } catch (Exception e) {
                    if (encMime.equals("video/hevc")) {
                        if (encoder != null) {
                            try {
                                encoder.release();
                            } catch (Exception ignored) {
                            }
                            encoder = null;
                        }
                        postStatus("HEVC support nahi hai, H.264 use kar raha hoon");
                        encoder = createEncoder("video/avc", encW, encH, target, fps);
                        encMime = "video/avc";
                    } else {
                        throw e;
                    }
                }
                usedCodec = encMime.equals("video/hevc") ? "H.265 (HEVC)" : "H.264 (AVC)";

                Surface surface = encoder.createInputSurface();
                decoder = MediaCodec.createDecoderByType(vMime);
                decoder.configure(vFmt, surface, null, 0);
                vExt.selectTrack(vTrackIdx);
                encoder.start();
                decoder.start();

                // ---- main loop ----
                ByteBuffer audioBuf = ByteBuffer.allocateDirect(1024 * 1024);
                MediaCodec.BufferInfo dInfo = new MediaCodec.BufferInfo();
                MediaCodec.BufferInfo eInfo = new MediaCodec.BufferInfo();
                MediaCodec.BufferInfo aInfo = new MediaCodec.BufferInfo();
                boolean decoderEosSignaled = false;
                boolean encoderEos = false;
                int muxVideoTrack = -1;

                while (!cancelled && !encoderEos) {
                    // 1. feed decoder input
                    if (!decoderEosSignaled) {
                        int inIdx = decoder.dequeueInputBuffer(10000);
                        if (inIdx >= 0) {
                            ByteBuffer buf = decoder.getInputBuffer(inIdx);
                            int sampleSize = vExt.readSampleData(buf, 0);
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                decoderEosSignaled = true;
                            } else {
                                long pts = vExt.getSampleTime();
                                int flags = vExt.getSampleFlags();
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, flags);
                                vExt.advance();
                            }
                        }
                    }

                    // 2. drain decoder output -> encoder input surface
                    int dOut = decoder.dequeueOutputBuffer(dInfo, 10000);
                    if (dOut >= 0) {
                        if ((dInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoder.signalEndOfInputStream();
                            decoder.releaseOutputBuffer(dOut, false);
                        } else {
                            decoder.releaseOutputBuffer(dOut, true);
                            if (durUs > 0 && dInfo.presentationTimeUs >= 0) {
                                int pct = (int) (dInfo.presentationTimeUs * 100 / durUs);
                                if (pct > 100) pct = 100;
                                postProgressThrottled(pct);
                            }
                        }
                    }

                    // 3. drain encoder output -> muxer
                    int eOut = encoder.dequeueOutputBuffer(eInfo, 10000);
                    if (eOut == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat outFmt = encoder.getOutputFormat();
                        muxVideoTrack = muxer.addTrack(outFmt);
                        if (audioDone || muxAudioTrack >= 0) {
                            muxer.start();
                            muxerStarted = true;
                        }
                    } else if (eOut >= 0) {
                        ByteBuffer buf = encoder.getOutputBuffer(eOut);
                        if (muxerStarted && buf != null
                                && (eInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                                && eInfo.size > 0) {
                            muxer.writeSampleData(muxVideoTrack, buf, eInfo);
                        }
                        if ((eInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoderEos = true;
                        }
                        encoder.releaseOutputBuffer(eOut, false);
                    }

                    // 4. audio passthrough (one sample per loop round)
                    if (muxerStarted && !audioDone && aExt != null) {
                        int aSize = aExt.readSampleData(audioBuf, 0);
                        if (aSize < 0) {
                            audioDone = true;
                        } else {
                            aInfo.set(0, aSize, aExt.getSampleTime(), aExt.getSampleFlags());
                            muxer.writeSampleData(muxAudioTrack, audioBuf, aInfo);
                            aExt.advance();
                        }
                    }
                }

                if (cancelled) {
                    throw new IOException("Cancel kar diya");
                }
                if (!encoderEos) {
                    throw new IOException("Render beech me ruk gaya");
                }

                // ---- finish ----
                if (muxerStarted) {
                    muxer.stop();
                    muxerStopped = true;
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Video.Media.IS_PENDING, 0);
                resolver.update(outUri, done, null, null);

                long newSize = -1;
                Cursor c = null;
                try {
                    c = resolver.query(outUri,
                            new String[]{OpenableColumns.SIZE}, null, null, null);
                    if (c != null && c.moveToFirst()) {
                        int si = c.getColumnIndex(OpenableColumns.SIZE);
                        if (si >= 0) newSize = c.getLong(si);
                    }
                } catch (Exception ignored) {
                } finally {
                    if (c != null) c.close();
                }
                success = true;
                postDone(outUri, newSize, usedCodec);
            } catch (Exception e) {
                if (cancelled) {
                    postCancelled();
                } else {
                    postError(e.getMessage() != null ? e.getMessage() : "Pata nahi kya hua");
                }
            } finally {
                if (decoder != null) {
                    try {
                        decoder.stop();
                    } catch (Exception ignored) {
                    }
                    try {
                        decoder.release();
                    } catch (Exception ignored) {
                    }
                }
                if (encoder != null) {
                    try {
                        encoder.stop();
                    } catch (Exception ignored) {
                    }
                    try {
                        encoder.release();
                    } catch (Exception ignored) {
                    }
                }
                if (muxer != null) {
                    if (muxerStarted && !muxerStopped) {
                        try {
                            muxer.stop();
                        } catch (Exception ignored) {
                        }
                    }
                    try {
                        muxer.release();
                    } catch (Exception ignored) {
                    }
                }
                if (vExt != null) vExt.release();
                if (aExt != null) aExt.release();
                if (inPfd != null) {
                    try {
                        inPfd.close();
                    } catch (Exception ignored) {
                    }
                }
                if (outPfd != null) {
                    try {
                        outPfd.close();
                    } catch (Exception ignored) {
                    }
                }
                if (!success && outUri != null) {
                    try {
                        resolver.delete(outUri, null, null);
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        private static boolean hasEncoder(String mime) {
            try {
                MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
                for (MediaCodecInfo info : list.getCodecInfos()) {
                    if (!info.isEncoder()) continue;
                    for (String t : info.getSupportedTypes()) {
                        if (t.equalsIgnoreCase(mime)) return true;
                    }
                }
            } catch (Exception ignored) {
            }
            return false;
        }

        private static MediaCodec createEncoder(String mime, int w, int h,
                                                long bitrate, int fps) throws IOException {
            MediaCodec enc = MediaCodec.createEncoderByType(mime);
            MediaFormat fmt = MediaFormat.createVideoFormat(mime, w, h);
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, (int) bitrate);
            fmt.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
            fmt.setInteger(MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            return enc;
        }

        private void postProgressThrottled(int pct) {
            long now = SystemClock.uptimeMillis();
            if (now - lastProgressTime >= 200 || pct - lastProgressPct >= 2 || pct >= 100) {
                lastProgressTime = now;
                lastProgressPct = pct;
                postProgress(pct);
            }
        }

        private void postProgress(final int pct) {
            final MainActivity a = activityRef.get();
            if (a != null) a.runOnUiThread(() -> a.onTranscodeProgress(pct));
        }

        private void postStatus(final String msg) {
            final MainActivity a = activityRef.get();
            if (a != null) a.runOnUiThread(() -> a.onTranscodeStatus(msg));
        }

        private void postDone(final Uri uri, final long newSize, final String codec) {
            final MainActivity a = activityRef.get();
            if (a != null) a.runOnUiThread(() -> a.onTranscodeDone(uri, newSize, codec));
        }

        private void postError(final String msg) {
            final MainActivity a = activityRef.get();
            if (a != null) a.runOnUiThread(() -> a.onTranscodeError(msg));
        }

        private void postCancelled() {
            final MainActivity a = activityRef.get();
            if (a != null) a.runOnUiThread(() -> a.onTranscodeCancelled());
        }
    }
}
