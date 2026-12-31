package org.nux.nusanode;
import android.app.*; import android.content.*; import android.os.*; import android.webkit.*; import android.util.Base64;
import java.io.*; import org.json.*;
public class Main extends Activity {
  WebView w;
  public void onCreate(Bundle s){ super.onCreate(s); w=new WebView(this);
    w.getSettings().setJavaScriptEnabled(true); w.getSettings().setDomStorageEnabled(true);
    w.setWebChromeClient(new WebChromeClient()); w.addJavascriptInterface(new Bridge(),"N");
    w.loadUrl("file:///android_asset/index.html"); setContentView(w); registerReceiver(pasang,new IntentFilter(PASANG)); checkUpdate(false); }
  protected void onDestroy(){ unregisterReceiver(pasang); super.onDestroy(); }
  static final String PASANG="org.nux.nusanode.PASANG";
  static volatile boolean mengunduh;
  /* status dari pemasang Android: minta konfirmasi pengguna, batal, atau gagal */
  final BroadcastReceiver pasang=new BroadcastReceiver(){ public void onReceive(Context c,Intent i){
    int st=i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS,-1);
    if(st==android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION){
      try{ startActivity((Intent)i.getParcelableExtra(Intent.EXTRA_INTENT)); }catch(Exception e){ msg(tr("Pemasang tidak bisa dibuka","Cannot open the installer")); } }
    else if(st==android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED) msg(tr("Pemasangan dibatalkan","Installation cancelled"));
    else if(st!=android.content.pm.PackageInstaller.STATUS_SUCCESS)
      msg(tr("Gagal memasang: ","Install failed: ")+i.getStringExtra(android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE)); }};
  /* unduh APK langsung ke sesi pemasang, tanpa browser dan tanpa izin penyimpanan */
  void unduh(final String link){
    if(mengunduh) return; mengunduh=true;
    final ProgressDialog d=new ProgressDialog(this); d.setMessage(tr("Mengunduh update. Jangan tutup aplikasi.","Downloading update. Keep the app open."));
    d.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL); d.setMax(100); d.setCancelable(false); d.show();
    new Thread(new Runnable(){public void run(){
      android.content.pm.PackageInstaller pi=getPackageManager().getPackageInstaller(); int id=-1;
      try{ java.net.HttpURLConnection h=(java.net.HttpURLConnection)new java.net.URL(link).openConnection();
        h.setConnectTimeout(15000); h.setReadTimeout(30000); h.setRequestProperty("User-Agent","NusaNode");
        if(h.getResponseCode()!=200) throw new IOException("HTTP "+h.getResponseCode());
        long size=h.getContentLength(), total=0;
        android.content.pm.PackageInstaller.SessionParams sp=new android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(getPackageName()); id=pi.createSession(sp);
        android.content.pm.PackageInstaller.Session s=pi.openSession(id);
        try{ InputStream in=h.getInputStream(); OutputStream o=s.openWrite("apk",0,size>0?size:-1);
          byte[] b=new byte[65536]; int n,last=-1;
          while((n=in.read(b))>0){ o.write(b,0,n); total+=n; final int pct=size>0?(int)(total*100/size):0;
            if(pct!=last){ last=pct; runOnUiThread(new Runnable(){public void run(){ d.setProgress(pct); }}); } }
          if(size>0&&total!=size) throw new IOException(tr("Unduhan terputus","Download interrupted"));
          s.fsync(o); o.close(); in.close();
          s.commit(PendingIntent.getBroadcast(Main.this,id,new Intent(PASANG).setPackage(getPackageName()),PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender());
        } finally{ s.close(); }
      }catch(Exception e){ if(id>=0) try{ pi.abandonSession(id); }catch(Exception x){}
        msg(tr("Gagal mengunduh: ","Download failed: ")+e.getMessage()); }
      mengunduh=false; runOnUiThread(new Runnable(){public void run(){ try{ d.dismiss(); }catch(Exception e){} }});
    }}).start(); }
  void back(final int id,final boolean ok,final String s){ runOnUiThread(new Runnable(){public void run(){
    try{ w.evaluateJavascript("cb("+id+","+ok+",'"+Base64.encodeToString(s.getBytes("UTF-8"),2)+"')",null); }catch(Exception e){} }}); }
  String tr(String id,String en){ return "en".equals(Node.prefs(this).getString("lang","id"))?en:id; }
  void msg(final String m){ runOnUiThread(new Runnable(){public void run(){
    new android.app.AlertDialog.Builder(Main.this).setMessage(m).setPositiveButton("OK",null).show(); }}); }
  protected void onActivityResult(int req,int res,final Intent i){
    if(req==8){ if(res==RESULT_OK&&i!=null&&i.getData()!=null) impor(i.getData()); return; }
    if(req!=7) return; final File f=new File(Node.prefs(this).getString("tmp",""));
    final android.net.Uri u=res==RESULT_OK&&i!=null?i.getData():null;
    new Thread(new Runnable(){public void run(){
      if(u!=null) try{ InputStream in=new FileInputStream(f); OutputStream o=getContentResolver().openOutputStream(u);
        byte[] b=new byte[4096]; int n; while((n=in.read(b))>0) o.write(b,0,n); o.close(); in.close();
        msg(tr("Cadangan tersimpan. File ini berisi private key, jaga kerahasiaannya.","Backup saved. It contains private keys, keep it secret.")); }catch(Exception e){ msg(tr("Gagal menyimpan: ","Save failed: ")+e.getMessage()); }
      else msg(tr("Cadangan dibatalkan, tidak ada file yang disimpan.","Backup cancelled, no file saved."));
      f.delete(); }}).start(); }
  void impor(final android.net.Uri u){
    final ProgressDialog d=ProgressDialog.show(this,null,tr("Mengimpor dan memindai blok. Jangan tutup aplikasi.","Importing and scanning blocks. Keep the app open."),true,false);
    new Thread(new Runnable(){public void run(){ File f=new File(getFilesDir(),"impor.tmp"); String[] r;
      try{ InputStream in=getContentResolver().openInputStream(u); OutputStream o=new FileOutputStream(f);
        byte[] b=new byte[4096]; int n; long total=0; while((n=in.read(b))>0){ total+=n; if(total>20000000) throw new IOException("File > 20 MB"); o.write(b,0,n); } o.close(); in.close();
        r=Node.cli(Main.this,"-rpcclienttimeout=0","importwallet",f.getPath());
      }catch(Exception e){ r=new String[]{"1",e.getMessage()}; }
      f.delete(); final boolean ok=r[0].equals("0");
      msg(ok?tr("Impor file cadangan selesai","Backup file imported"):tr("Impor gagal: ","Import failed: ")+r[1]);
      runOnUiThread(new Runnable(){public void run(){ try{ d.dismiss(); }catch(Exception e){} if(ok) w.evaluateJavascript("pakai('airdrop')",null); }});
    }}).start(); }
  int build(){ try{ return getPackageManager().getPackageInfo(getPackageName(),0).versionCode; }catch(Exception e){ return 0; } }
  /* v1.2.3 -> 10203, sama dengan rumus di build.yml */
  static int kode(String tag){ String[] p=tag.replaceFirst("^[vV]","").split("-")[0].split("\\.");
    int c=0; for(int i=0;i<3;i++) c=c*100+(i<p.length?Integer.parseInt(p[i]):0); return c; }
  void checkUpdate(final boolean manual){ new Thread(new Runnable(){public void run(){
    try{ BufferedReader a=new BufferedReader(new InputStreamReader(getAssets().open("repo.txt"))); String repo=a.readLine().trim(); a.close();
      java.net.HttpURLConnection h=(java.net.HttpURLConnection)new java.net.URL("https://api.github.com/repos/"+repo+"/releases/latest").openConnection();
      h.setConnectTimeout(15000); h.setReadTimeout(15000); h.setRequestProperty("User-Agent","NusaNode");
      if(h.getResponseCode()!=200) throw new IOException("GitHub HTTP "+h.getResponseCode());
      JSONObject j=new JSONObject(Node.read(h.getInputStream())); final String tag=j.getString("tag_name");
      int latest=kode(tag); String url="";
      JSONArray as=j.getJSONArray("assets"); for(int i=0;i<as.length();i++){ String u=as.getJSONObject(i).getString("browser_download_url"); if(u.endsWith(".apk")) url=u; }
      if(latest<=build()||!url.startsWith("https://github.com/")){ if(manual) msg(tr("Aplikasi sudah versi terbaru","The app is up to date")); return; }
      final String link=url;
      runOnUiThread(new Runnable(){public void run(){ if(isFinishing()) return;
        new android.app.AlertDialog.Builder(Main.this).setMessage(tr("Update tersedia: ","Update available: ")+tag+tr("\nPasang menimpa aplikasi ini, jangan uninstall.","\nInstall over this app, do not uninstall."))
          .setPositiveButton(tr("Unduh","Download"),new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int x){
            unduh(link); }})
          .setNegativeButton(tr("Nanti","Later"),null).show(); }});
    }catch(Exception e){ if(manual) msg(tr("Gagal cek update: ","Update check failed: ")+e.getMessage()); } }}).start(); }
  class Bridge {
    @JavascriptInterface public String version(){ try{ return "Versi "+getPackageManager().getPackageInfo(getPackageName(),0).versionName; }catch(Exception e){ return ""; } }
    @JavascriptInterface public void update(){ checkUpdate(true); }
    @JavascriptInterface public void cli(final int id,final String json){ new Thread(new Runnable(){public void run(){
      try{ JSONArray a=new JSONArray(json); String[] x=new String[a.length()]; for(int i=0;i<x.length;i++) x[i]=a.getString(i);
        String[] r=Node.cli(Main.this,x); back(id,r[0].equals("0"),r[1]); }catch(Exception e){ back(id,false,e.toString()); } }}).start(); }
    @JavascriptInterface public void server(final int id,final String path){ new Thread(new Runnable(){public void run(){ back(id,true,Node.call(Main.this,path)); }}).start(); }
    @JavascriptInterface public void serverLn(final int id,final String target){ new Thread(new Runnable(){public void run(){ back(id,true,Node.call(Main.this,"claim-ln",target)); }}).start(); }
    @JavascriptInterface public String paste(){ try{ return ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip().getItemAt(0).coerceToText(Main.this).toString(); }catch(Exception e){ return ""; } }
    @JavascriptInterface public boolean elnux(String nusan){ if(nusan.matches("[1-9][0-9]{0,8}")) try{ startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("elnux://terima?nominal="+nusan)).setPackage("org.nusacoin.elnux")); return true; }catch(Exception e){}
      try{ Intent i=getPackageManager().getLaunchIntentForPackage("org.nusacoin.elnux");
      if(i!=null){ startActivity(i); return true; } }catch(Exception e){} return false; }
    /* buka halaman unduh resmi di browser */
    @JavascriptInterface public void web(String app){ try{ startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://nusanian.github.io/"+("nukids".equals(app)?"nukids":"elnux")+"/"))); }
      catch(Exception e){ msg(tr("Browser tidak ditemukan","No browser found")); } }
    @JavascriptInterface public void start(){ startService(new Intent(Main.this,Node.class)); }
    @JavascriptInterface public void stop(){ Node.on=false; stopService(new Intent(Main.this,Node.class)); }
    @JavascriptInterface public String get(String k){ return Node.prefs(Main.this).getString(k,""); }
    @JavascriptInterface public void set(String k,String v){ Node.prefs(Main.this).edit().putString(k,v).apply(); }
    @JavascriptInterface public void restore(){ runOnUiThread(new Runnable(){public void run(){
      try{ startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),8); }
      catch(Exception e){ msg(tr("Pemilih file tidak tersedia di HP ini","No file picker on this phone")); } }}); }
    @JavascriptInterface public void backup(){ new Thread(new Runnable(){public void run(){
      final String name="cadangan-nusanode-"+System.currentTimeMillis()+".txt"; File f=new File(getFilesDir(),name);
      String[] r=Node.cli(Main.this,"dumpwallet",f.getPath()); if(!r[0].equals("0")){ msg(r[1]); return; }
      Node.prefs(Main.this).edit().putString("tmp",f.getPath()).apply();
      runOnUiThread(new Runnable(){public void run(){
        try{ startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE,name),7); }
        catch(Exception e){ new File(getFilesDir(),name).delete(); msg(tr("Pemilih file tidak tersedia di HP ini","No file picker on this phone")); } }}); }}).start(); }
    @JavascriptInterface public void copy(String s){ ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("nux",s)); }
  }
}
