package com.juan.retroportatil;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.database.Cursor;
import android.provider.DocumentsContract;
import org.json.JSONArray;
import java.util.ArrayList;
import android.view.View;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.webkit.*;
import java.io.*;
import java.util.HashMap;

public class MainActivity extends Activity {
    private static final String HOST = "app.local";
    private static final String HOME = "https://" + HOST + "/index.html";
    private WebView web;
    private ValueCallback<Uri[]> picker;
    private File porGuardar;
    private volatile ArrayList<Uri> carpeta = new ArrayList<Uri>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        web.setBackgroundColor(0xff1d31a8);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String scheme = u.getScheme();
                if ("blob".equals(scheme) || "data".equals(scheme)) return null;
                if (HOST.equals(u.getHost())) {
                    String p = u.getPath().substring(1);
                    if (p.startsWith("carpeta/")) {
                        try {
                            Uri f = carpeta.get(Integer.parseInt(p.substring(8)));
                            return reply("application/octet-stream", 200, "OK", getContentResolver().openInputStream(f));
                        } catch (Exception e) {
                            return reply("text/plain", 404, "Not Found", new ByteArrayInputStream(new byte[0]));
                        }
                    }
                    try {
                        return reply(mime(p), 200, "OK", getAssets().open(p));
                    } catch (IOException e) { /* no existe */ }
                }
                // La app trabaja sin internet: todo lo demás se rechaza.
                return reply("text/plain", 404, "Not Found", new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (HOME.equals(url)) v.clearHistory();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return !HOST.equals(Uri.parse(url).getHost());
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String url, String msg, final JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Retro Portátil").setMessage(msg).setCancelable(false)
                    .setPositiveButton("Entendido", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { r.confirm(); } }).show();
                return true;
            }
            @Override public boolean onJsConfirm(WebView v, String url, String msg, final JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Retro Portátil").setMessage(msg).setCancelable(false)
                    .setPositiveButton("Sí", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { r.confirm(); } })
                    .setNegativeButton("No", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { r.cancel(); } }).show();
                return true;
            }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                String[] t = p.getAcceptTypes();
                i.setType(t.length > 0 && t[0].startsWith("image/") ? "image/*" : "*/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try { startActivityForResult(i, 1); }
                catch (ActivityNotFoundException e) { picker = null; return false; }
                return true;
            }
        });
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public void exportar(final String nombre, String texto, final boolean compartir) {
                try {
                    File dir = new File(getCacheDir(), "compartir");
                    dir.mkdirs();
                    final File f = new File(dir, new File(nombre).getName());
                    OutputStream o = new FileOutputStream(f);
                    try { o.write(texto.getBytes("UTF-8")); } finally { o.close(); }
                    runOnUiThread(new Runnable() { public void run() { entregar(f, compartir); } });
                } catch (IOException e) {
                    runOnUiThread(new Runnable() { public void run() { avisar("window.entregado && entregado(false)"); } });
                }
            }
            @JavascriptInterface public void elegirCarpeta() {
                runOnUiThread(new Runnable() { public void run() {
                    try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 2); }
                    catch (ActivityNotFoundException e) { avisar("carpetaFallida()"); }
                } });
            }
        }, "Android");
        web.loadUrl(HOME);
    }

    private void entregar(File f, boolean compartir) {
        try {
            if (compartir) {
                Uri u = Uri.parse("content://" + getPackageName() + ".archivos/" + Uri.encode(f.getName()));
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                    .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("", u));
                startActivity(Intent.createChooser(i, "Enviar partida"));
            } else {
                porGuardar = f;
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, f.getName()), 3);
            }
        } catch (ActivityNotFoundException e) { avisar("window.entregado && entregado(false)"); }
    }

    private void copiar(Uri destino) {
        boolean ok = false;
        try {
            InputStream in = new FileInputStream(porGuardar);
            OutputStream o = getContentResolver().openOutputStream(destino);
            try {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                ok = true;
            } finally { in.close(); o.close(); }
        } catch (Exception e) { ok = false; }
        avisar("window.entregado && entregado(" + ok + ")");
    }

    // Los botones de un control que la página no use no deben cerrar el juego.
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (KeyEvent.isGamepadButton(code)) return true;
        return super.onKeyDown(code, e);
    }

    private void avisar(String js) { web.evaluateJavascript(js, null); }

    // Recorre la carpeta y sus subcarpetas buscando juegos y paquetes.
    private void buscar(Uri arbol, String id, int nivel, ArrayList<Uri> uris, JSONArray nombres) {
        if (nivel > 5 || uris.size() >= 2000) return;
        String[] cols = { DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE };
        Cursor c = getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(arbol, id), cols, null, null, null);
        if (c == null) return;
        try {
            while (c.moveToNext()) {
                String hijo = c.getString(0), nombre = c.getString(1);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) buscar(arbol, hijo, nivel + 1, uris, nombres);
                else if (nombre != null && nombre.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(gb|gbc|gba|nds|zip|rar)") && uris.size() < 2000) {
                    uris.add(DocumentsContract.buildDocumentUriUsingTree(arbol, hijo));
                    nombres.put(nombre);
                }
            }
        } finally { c.close(); }
    }

    private void leerCarpeta(final Uri arbol) {
        new Thread(new Runnable() { public void run() {
            final ArrayList<Uri> uris = new ArrayList<Uri>();
            final JSONArray nombres = new JSONArray();
            String js;
            try {
                buscar(arbol, DocumentsContract.getTreeDocumentId(arbol), 0, uris, nombres);
                carpeta = uris;
                js = "importarCarpeta(" + nombres.toString() + ")";
            } catch (Exception e) { js = "carpetaFallida()"; }
            final String orden = js;
            runOnUiThread(new Runnable() { public void run() { avisar(orden); } });
        } }).start();
    }

    private static WebResourceResponse reply(String type, int code, String msg, InputStream in) {
        HashMap<String, String> h = new HashMap<String, String>();
        h.put("Access-Control-Allow-Origin", "*");
        return new WebResourceResponse(type, "utf-8", code, msg, h, in);
    }

    private static String mime(String p) {
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".js")) return "application/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".json")) return "application/json";
        if (p.endsWith(".wasm")) return "application/wasm";
        if (p.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        if (req == 2) {
            if (res == RESULT_OK && d != null && d.getData() != null) leerCarpeta(d.getData());
            return;
        }
        if (req == 3) {
            if (res == RESULT_OK && d != null && d.getData() != null && porGuardar != null) copiar(d.getData());
            return;
        }
        if (req != 1 || picker == null) return;
        Uri[] out = null;
        if (res == RESULT_OK && d != null) {
            ClipData c = d.getClipData();
            if (c != null) {
                out = new Uri[c.getItemCount()];
                for (int i = 0; i < out.length; i++) out[i] = c.getItemAt(i).getUri();
            } else if (d.getData() != null) out = new Uri[] { d.getData() };
        }
        picker.onReceiveValue(out);
        picker = null;
    }

    private boolean playing() {
        String u = web.getUrl();
        return u != null && u.contains("/play.html");
    }

    private void save() { web.evaluateJavascript("window.guardar && window.guardar()", null); }

    @Override public void onBackPressed() {
        if (!playing()) { super.onBackPressed(); return; }
        save();
        new AlertDialog.Builder(this).setMessage("¿Salir del juego?")
            .setPositiveButton("Salir", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    web.evaluateJavascript("window.salir ? window.salir() : location.replace('index.html')", null);
                }
            })
            .setNegativeButton("Seguir jugando", null).show();
    }

    @Override protected void onPause() { if (playing()) save(); super.onPause(); web.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
    }
}
