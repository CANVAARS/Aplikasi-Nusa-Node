package org.nux.nusanode;
import android.app.*; import android.content.*; import android.os.*; import android.webkit.*; import android.util.Base64;
import java.io.*; import org.json.*;
public class Main extends Activity {
  WebView w;
  public void onCreate(Bundle s){ super.onCreate(s); w=new WebView(this);
    w.getSettings().setJavaScriptEnabled(true); w.getSettings().setDomStorageEnabled(true);
    w.setWebChromeClient(new WebChromeClient()); w.addJavascriptInterface(new Bridge(),"N");
    w.loadUrl("file:///android_asset/index.html"); setContentView(w); checkUpdate(false); }
  void back(final int id,final boolean ok,final String s){ runOnUiThread(new Runnable(){public void run(){
    try{ w.evaluateJavascript("cb("+id+","+ok+",'"+Base64.encodeToString(s.getBytes("UTF-8"),2)+"')",null); }catch(Exception e){} }}); }
  void msg(final String m){ runOnUiThread(new Runnable(){public void run(){
    new android.app.AlertDialog.Builder(Main.this).setMessage(m).setPositiveButton("OK",null).show(); }}); }
  protected void onActivityResult(int req,int res,final Intent i){
    if(req!=7) return; final File f=new File(Node.prefs(this).getString("tmp",""));
    final android.net.Uri u=res==RESULT_OK&&i!=null?i.getData():null;
    new Thread(new Runnable(){public void run(){
      if(u!=null) try{ InputStream in=new FileInputStream(f); OutputStream o=getContentResolver().openOutputStream(u);
        byte[] b=new byte[4096]; int n; while((n=in.read(b))>0) o.write(b,0,n); o.close(); in.close();
        msg("Cadangan tersimpan. File ini berisi private key, jaga kerahasiaannya."); }catch(Exception e){ msg("Gagal menyimpan: "+e.getMessage()); }
      else msg("Cadangan dibatalkan, tidak ada file yang disimpan.");
      f.delete(); }}).start(); }
  int build(){ try{ return getPackageManager().getPackageInfo(getPackageName(),0).versionCode; }catch(Exception e){ return 0; } }
  /* "v1.2.3" -> 10203, rumus yang sama dengan versionCode di workflow */
  static int kode(String tag){ String[] p=tag.replaceFirst("^[vV]","").split("-")[0].split("\\."); int k=0;
    for(int i=0;i<3;i++) k=k*100+(i<p.length?Integer.parseInt(p[i]):0); return k; }
  void checkUpdate(final boolean manual){ new Thread(new Runnable(){public void run(){
    try{ BufferedReader a=new BufferedReader(new InputStreamReader(getAssets().open("repo.txt"))); String repo=a.readLine().trim(); a.close();
      java.net.HttpURLConnection h=(java.net.HttpURLConnection)new java.net.URL("https://api.github.com/repos/"+repo+"/releases/latest").openConnection();
      h.setConnectTimeout(15000); h.setReadTimeout(15000); h.setRequestProperty("User-Agent","NusaNode");
      if(h.getResponseCode()!=200) throw new IOException("GitHub HTTP "+h.getResponseCode());
      JSONObject j=new JSONObject(Node.read(h.getInputStream())); final String tag=j.getString("tag_name");
      int latest=kode(tag); String url="";
      JSONArray as=j.getJSONArray("assets"); for(int i=0;i<as.length();i++){ String u=as.getJSONObject(i).getString("browser_download_url"); if(u.endsWith(".apk")) url=u; }
      if(latest<=build()||!url.startsWith("https://github.com/")){ if(manual) msg("Aplikasi sudah versi terbaru"); return; }
      final String link=url;
      runOnUiThread(new Runnable(){public void run(){ if(isFinishing()) return;
        new android.app.AlertDialog.Builder(Main.this).setMessage("Update tersedia: "+tag+"\nPasang menimpa aplikasi ini, jangan uninstall.")
          .setPositiveButton("Unduh",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int x){
            try{ startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(link))); }catch(Exception e){ msg("Browser tidak ditemukan"); } }})
          .setNegativeButton("Nanti",null).show(); }});
    }catch(Exception e){ if(manual) msg("Gagal cek update: "+e.getMessage()); } }}).start(); }
  class Bridge {
    @JavascriptInterface public String version(){ try{ return "Versi "+getPackageManager().getPackageInfo(getPackageName(),0).versionName; }catch(Exception e){ return ""; } }
    @JavascriptInterface public void update(){ checkUpdate(true); }
    @JavascriptInterface public void cli(final int id,final String json){ new Thread(new Runnable(){public void run(){
      try{ JSONArray a=new JSONArray(json); String[] x=new String[a.length()]; for(int i=0;i<x.length;i++) x[i]=a.getString(i);
        String[] r=Node.cli(Main.this,x); back(id,r[0].equals("0"),r[1]); }catch(Exception e){ back(id,false,e.toString()); } }}).start(); }
    @JavascriptInterface public void server(final int id,final String path){ new Thread(new Runnable(){public void run(){ back(id,true,Node.call(Main.this,path)); }}).start(); }
    @JavascriptInterface public void start(){ startService(new Intent(Main.this,Node.class)); }
    @JavascriptInterface public void stop(){ Node.on=false; stopService(new Intent(Main.this,Node.class)); }
    @JavascriptInterface public String get(String k){ return Node.prefs(Main.this).getString(k,""); }
    @JavascriptInterface public void set(String k,String v){ Node.prefs(Main.this).edit().putString(k,v).apply(); }
    @JavascriptInterface public void backup(){ new Thread(new Runnable(){public void run(){
      final String name="cadangan-nusanode-"+System.currentTimeMillis()+".txt"; File f=new File(getFilesDir(),name);
      String[] r=Node.cli(Main.this,"dumpwallet",f.getPath()); if(!r[0].equals("0")){ msg(r[1]); return; }
      Node.prefs(Main.this).edit().putString("tmp",f.getPath()).apply();
      runOnUiThread(new Runnable(){public void run(){
        try{ startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE,name),7); }
        catch(Exception e){ new File(getFilesDir(),name).delete(); msg("Pemilih file tidak tersedia di HP ini"); } }}); }}).start(); }
    @JavascriptInterface public void copy(String s){ ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("nux",s)); }
  }
}
