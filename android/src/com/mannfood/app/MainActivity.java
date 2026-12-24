package com.mannfood.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.net.InetAddress;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import android.widget.FrameLayout;

public class MainActivity extends Activity {
    private static final String APP_URL = "__APP_URL__";
    private static final String APP_NAME = "__APP_NAME__";
    private static final String APP_COLOR = "__APP_COLOR__";
    private static final String APP_ROLE = "__APP_ROLE__";
    private static final String APP_USER_AGENT = "__APP_USER_AGENT__";
    private static final String MODE_KEY = "mannfood-app-mode";
    private static final int REQ_FILE = 1001;
    private static final int REQ_LOCATION = 1002;

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private GeolocationPermissions.Callback geoCallback;
    private String geoOrigin;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean redirectedToApp = false;
    private boolean dnsCheckInProgress = false;
    private boolean wrapperFallbackUsed = false;
    private int probeAttempts = 0;
    private final Set<String> rejectedFrameHosts = new HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(webView);

        WebSettings s = webView.getSettings();
        // Append a fixed role marker while preserving the device WebView
        // User-Agent. The share wrapper may drop ?app=<role> before the app
        // iframe loads, but the iframe inherits this WebView User-Agent, so
        // the web app can reliably detect its role from navigator.userAgent
        // (and the server can see it on requests) as "MANNFood/1.4 role=<role>".
        String originalUserAgent = s.getUserAgentString();
        if (originalUserAgent == null || originalUserAgent.trim().isEmpty()) {
            s.setUserAgentString(APP_USER_AGENT);
        } else if (!originalUserAgent.contains(APP_USER_AGENT)) {
            s.setUserAgentString(originalUserAgent + " " + APP_USER_AGENT);
        }
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setGeolocationEnabled(true);
        s.setSupportMultipleWindows(false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleUrl(request.getUrl());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(Uri.parse(url));
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                // Seed the mode as early as possible on whatever origin is loading.
                seedMode(view);
                if (isWrapperUrl(url) && !redirectedToApp) {
                    probeAttempts = 0;
                    handler.postDelayed(probeRunnable, 400);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // Persist the mode on the loaded origin (the app origin itself
                // once we have navigated directly to it).
                seedMode(view);
                if (isWrapperUrl(url) && !redirectedToApp) {
                    handler.postDelayed(probeRunnable, 400);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request.isForMainFrame()) {
                    String failingUrl = request.getUrl() == null ? "" : request.getUrl().toString();
                    if (!isWrapperUrl(failingUrl) && !wrapperFallbackUsed) {
                        // A direct frame navigation failed: return to the known
                        // public share wrapper instead of stranding the user
                        // on a browser error page.
                        wrapperFallbackUsed = true;
                        redirectedToApp = false;
                        dnsCheckInProgress = false;
                        view.loadUrl(APP_URL);
                        return;
                    }
                    String html = "<html dir='rtl' lang='ar'><head><meta charset='utf-8'>"
                            + "<meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                            + "<body style='font-family:sans-serif;background:" + APP_COLOR + ";color:#fff;"
                            + "display:flex;align-items:center;justify-content:center;height:100vh;margin:0'>"
                            + "<div style='text-align:center;padding:24px'>"
                            + "<h2>" + APP_NAME + "</h2><p>ما قدرنا نتصل. تأكد من الإنترنت وجرّب مرة ثانية.</p>"
                            + "<button onclick=\"location.href='" + APP_URL + "'\" "
                            + "style='background:#fff;color:" + APP_COLOR + ";border:0;border-radius:12px;"
                            + "padding:14px 28px;font-size:17px'>إعادة المحاولة</button>"
                            + "</div></body></html>";
                    view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try {
                    startActivityForResult(intent, REQ_FILE);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin,
                    GeolocationPermissions.Callback callback) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED
                        || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED) {
                    callback.invoke(origin, true, false);
                } else {
                    geoOrigin = origin;
                    geoCallback = callback;
                    requestPermissions(new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
                }
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                request.deny();
            }
        });

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(APP_URL);
        }
    }


    private boolean isWrapperUrl(String url) {
        if (url == null) return false;
        try {
            String host = Uri.parse(url).getHost();
            return host != null && (host.equals("muse.ai") || host.endsWith(".muse.ai"));
        } catch (Exception e) {
            return false;
        }
    }

    /** Write the fixed app mode into localStorage of the current main-frame origin. */
    private void seedMode(WebView view) {
        String js = "(function(){try{localStorage.setItem('" + MODE_KEY + "','" + APP_ROLE
                + "');}catch(e){}})()";
        view.evaluateJavascript(js, null);
    }

    /**
     * The public share page embeds the real app in an iframe, possibly on a
     * different origin, where top-frame localStorage injection cannot reach.
     * Probe the DOM for the app iframe: seed same-origin frames directly, and
     * Only a frame URL that passes FrameUrlValidator and public DNS checks
     * is navigated to directly, with ?app=<role> appended. Internal or
     * placeholder frames are ignored and the public wrapper remains loaded.
     * Runs a bounded number of times after load.
     */
    private final Runnable probeRunnable = new Runnable() {
        @Override
        public void run() {
            if (redirectedToApp || webView == null) return;
            String current = webView.getUrl();
            if (!isWrapperUrl(current)) return;
            if (++probeAttempts > 24) return;
            // Seed only the outer public wrapper origin here. Never rewrite
            // an iframe src from JS: internal placeholder frames such as
            // space.hatch.invalid must not be navigated to. Java validates
            // any candidate frame URL before a direct navigation.
            String js = "(function(){"
                    + "try{localStorage.setItem('" + MODE_KEY + "','" + APP_ROLE + "');}catch(e){}"
                    + "var out=[];var fs=document.querySelectorAll('iframe');"
                    + "for(var i=0;i<fs.length;i++){var f=fs[i];var src=f.src||'';"
                    + "var r=f.getBoundingClientRect();"
                    + "out.push({src:src,area:Math.round(r.width*r.height)});}"
                    + "return JSON.stringify(out);})()";
            webView.evaluateJavascript(js, new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String value) {
                    if (redirectedToApp || value == null || value.equals("null")) {
                        handler.postDelayed(probeRunnable, 500);
                        return;
                    }
                    try {
                        Object parsed = new JSONTokener(value).nextValue();
                        if (!(parsed instanceof String)) {
                            handler.postDelayed(probeRunnable, 500);
                            return;
                        }
                        JSONArray frames = new JSONArray((String) parsed);
                        String best = null;
                        long bestArea = -1;
                        for (int i = 0; i < frames.length(); i++) {
                            JSONObject f = frames.getJSONObject(i);
                            String src = f.optString("src", "");
                            long area = f.optLong("area", 0);
                            if (src.isEmpty()) continue;
                            // Hard gate: only a confirmed public HTTPS DNS
                            // name may be navigated to directly. Internal,
                            // reserved, .invalid, localhost and IP-literal
                            // frames are ignored and the wrapper stays put.
                            if (!FrameUrlValidator.isPublicHttpsUrl(src)) continue;
                            String host = Uri.parse(src).getHost();
                            if (host == null || rejectedFrameHosts.contains(
                                    host.toLowerCase(Locale.US))) continue;
                            if (area > bestArea) { bestArea = area; best = src; }
                        }
                        if (best != null) {
                            verifyDnsAndNavigate(best);
                            return;
                        }
                    } catch (Exception ignored) {
                        // Keep probing until the attempt budget runs out.
                    }
                    handler.postDelayed(probeRunnable, 500);
                }
            });
        }
    };


    /**
     * Resolve a validated frame host off the UI thread and navigate only if
     * every resolved address is public. Any DNS failure or private/reserved
     * address leaves the WebView on the public share wrapper with
     * ?app=<role> and the seeded localStorage mode.
     */
    private void verifyDnsAndNavigate(final String frameUrl) {
        if (dnsCheckInProgress || redirectedToApp) return;
        final String host = Uri.parse(frameUrl).getHost();
        if (host == null) return;
        dnsCheckInProgress = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean publicHost = false;
                try {
                    InetAddress[] addresses = InetAddress.getAllByName(host);
                    publicHost = addresses.length > 0;
                    for (InetAddress address : addresses) {
                        if (!FrameUrlValidator.isPublicAddress(address)) {
                            publicHost = false;
                            break;
                        }
                    }
                } catch (Exception ignored) {
                    publicHost = false;
                }
                final boolean allowed = publicHost;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        dnsCheckInProgress = false;
                        if (webView == null || redirectedToApp) return;
                        if (!allowed) {
                            rejectedFrameHosts.add(host.toLowerCase(Locale.US));
                            if (isWrapperUrl(webView.getUrl())) {
                                handler.postDelayed(probeRunnable, 500);
                            }
                            return;
                        }
                        redirectedToApp = true;
                        String sep = frameUrl.contains("?") ? "&" : "?";
                        String target = frameUrl.contains("app=")
                                ? frameUrl
                                : frameUrl + sep + "app=" + APP_ROLE + "#app=" + APP_ROLE;
                        webView.loadUrl(target);
                    }
                });
            }
        }).start();
    }

    /** Block main-frame navigation to clearly internal/reserved hosts. */
    private boolean isUnsafeInternalUrl(Uri uri) {
        String host = uri.getHost();
        if (host == null) return true;
        host = host.toLowerCase(Locale.US);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.equals("localhost") || host.endsWith(".localhost")
                || host.endsWith(".invalid") || host.endsWith(".local")
                || host.endsWith(".internal") || host.endsWith(".intranet")
                || host.endsWith(".corp") || host.endsWith(".home")
                || host.endsWith(".lan") || host.endsWith(".onion")
                || host.endsWith(".test") || host.endsWith(".example")) {
            return true;
        }
        // IP-literal hosts are allowed only when the literal itself is public.
        try {
            if (host.matches("[0-9.]+") || host.contains(":")) {
                return !FrameUrlValidator.isPublicAddress(InetAddress.getByName(host));
            }
        } catch (Exception e) {
            return true;
        }
        return false;
    }

    private boolean handleUrl(Uri uri) {
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        if (scheme.equals("http") || scheme.equals("https")) {
            // Stay on the current page rather than following a link or
            // redirect into an internal/placeholder host.
            return isUnsafeInternalUrl(uri);
        }
        try {
            Intent intent;
            if (scheme.equals("intent")) {
                intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME);
            } else {
                intent = new Intent(Intent.ACTION_VIEW, uri);
            }
            startActivity(intent);
        } catch (Exception ignored) {
            // No external app can handle it; stay inside MANN Food.
        }
        return true;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE && fileCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    result = new Uri[n];
                    for (int i = 0; i < n; i++) result[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    result = new Uri[]{data.getData()};
                }
            }
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOCATION && geoCallback != null) {
            boolean granted = false;
            for (int r : grantResults) if (r == PackageManager.PERMISSION_GRANTED) granted = true;
            geoCallback.invoke(geoOrigin, granted, false);
            geoCallback = null;
            geoOrigin = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}
