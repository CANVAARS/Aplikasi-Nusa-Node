package org.nux.nusanode;
import android.app.*; import android.content.*; import android.os.*;
import java.io.*; import java.net.*; import java.util.*;
import org.json.*;
public class Node extends Service {
  static java.lang.Process p; static Thread beat; static volatile boolean on;
  PowerManager.WakeLock wl;
  static ProcessBuilder pb(Context c,String bin,List<String> args){
    File d=new File(c.getFilesDir(),"data"); d.mkdirs();
    List<String> a=new ArrayList<String>(); a.add(c.getApplicationInfo().nativeLibraryDir+"/"+bin); a.add("-datadir="+d); a.addAll(args);
    ProcessBuilder b=new ProcessBuilder(a).redirectErrorStream(true); b.environment().put("GLIBC_TUNABLES","glibc.pthread.rseq=0"); return b; }
  static String[] cli(Context c,String... args){
    try{ java.lang.Process q=pb(c,"libnusacoincli.so",Arrays.asList(args)).start();
      String s=read(q.getInputStream()); return new String[]{""+q.waitFor(),s.trim()};
    }catch(Exception e){ return new String[]{"1",e.toString()}; } }
  static String read(InputStream in)throws IOException{ ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[4096]; int n;
    while((n=in.read(b))>0) o.write(b,0,n); in.close(); return o.toString("UTF-8"); }
  static void drain(final java.lang.Process q,final File f){ new Thread(new Runnable(){public void run(){
    try{ InputStream in=q.getInputStream(); FileOutputStream o=new FileOutputStream(f); byte[] b=new byte[4096]; int n; long size=0;
      while((n=in.read(b))>0){ if(size>1000000){ o.close(); o=new FileOutputStream(f); size=0; } o.write(b,0,n); size+=n; } o.close(); }catch(Exception e){} }}).start(); }
  static SharedPreferences prefs(Context c){ return c.getSharedPreferences("n",0); }
  /* kirim heartbeat atau klaim yang ditandatangani kunci wallet */
  static String call(Context c,String path){ return call(c,path,null); }
  static synchronized String call(Context c,String path,String target){
    try{ String url=prefs(c).getString("url",""), ad=prefs(c).getString("ad","");
      if(!url.startsWith("https://")||ad.length()==0) return "{\"error\":\"Server klaim atau alamat belum diatur\"}";
      JSONObject j=new JSONObject(); long t=System.currentTimeMillis()/1000; String msg=path+"|"+ad+"|"+t;
      if(path.equals("heartbeat")){ String[] r=cli(c,"getblockchaininfo"); if(!r[0].equals("0")) return "{\"error\":\"Node belum aktif\"}";
        JSONObject i=new JSONObject(r[1]); j.put("blocks",i.getInt("blocks")); j.put("hash",i.getString("bestblockhash"));
        msg+="|"+i.getInt("blocks")+"|"+i.getString("bestblockhash"); }
      if(target!=null){ j.put("target",target); msg+="|"+target; }
      String[] s=cli(c,"signmessage",ad,msg); if(!s[0].equals("0")) return "{\"error\":\"Gagal tanda tangan wallet\"}";
      j.put("address",ad); j.put("time",t); j.put("signature",s[1]);
      HttpURLConnection h=(HttpURLConnection)new URL(url.replaceAll("/+$","")+"/"+path).openConnection();
      h.setConnectTimeout(15000); h.setReadTimeout(45000); h.setDoOutput(true); h.setRequestProperty("Content-Type","application/json");
      OutputStream o=h.getOutputStream(); o.write(j.toString().getBytes("UTF-8")); o.close();
      int code=h.getResponseCode();
      String res;
      try{ res=read(code<400?h.getInputStream():h.getErrorStream()); new JSONObject(res); }
      catch(Exception e){ return "{\"error\":\"Server klaim error (HTTP "+code+")\"}"; } prefs(c).edit().putString("last",res).apply(); return res;
    }catch(Exception e){ return "{\"error\":\"Server tidak bisa dihubungi\"}"; } }
  public IBinder onBind(Intent i){return null;}
  public int onStartCommand(Intent i,int f,int id){
    startForeground(1,new Notification.Builder(this).setSmallIcon(getResources().getIdentifier("ic_notif","drawable",getPackageName())).setContentTitle("Nusa Node berjalan")
      .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,Main.class),67108864)).build());
    if(wl==null){ wl=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(1,"nux"); wl.acquire(); }
    on=true; new Thread(new Runnable(){public void run(){ launch(); }}).start();
    if(beat==null||!beat.isAlive()){ beat=new Thread(new Runnable(){public void run(){
      while(on){ try{ Thread.sleep(300000); }catch(InterruptedException e){ return; } if(on) call(Node.this,"heartbeat"); } }}); beat.start(); }
    return START_STICKY; }
  /* node hanya sesekali menulis ke disk; paksa simpan agar tidak mengulang dari awal bila dipaksa berhenti.
     gettxoutsetinfo menulis seluruh data chain ke disk sebelum menghitung. */
  static void jaga(final android.content.Context c,final java.lang.Process q){ new Thread(new Runnable(){public void run(){
    int simpan=0; long waktu=0; boolean sinkron=false;
    while(true){ try{ Thread.sleep(30000); }catch(InterruptedException e){ return; }
      try{ q.exitValue(); return; }catch(IllegalThreadStateException e){}
      try{ String[] r=cli(c,"getblockchaininfo"); if(!r[0].equals("0")) continue;
        org.json.JSONObject i=new org.json.JSONObject(r[1]); int h=i.getInt("blocks"); boolean s=!i.getBoolean("initialblockdownload")&&h>=i.getInt("headers")-1;
        if(h>simpan&&((s&&!sinkron)||System.currentTimeMillis()-waktu>300000)){
          if(cli(c,"-rpcclienttimeout=0","gettxoutsetinfo","none")[0].equals("0")){ simpan=h; waktu=System.currentTimeMillis(); sinkron=s; } }
      }catch(Exception e){} } }}).start(); }
  synchronized void launch(){
    if(p!=null) try{ p.exitValue(); }catch(IllegalThreadStateException e){ return; }
    List<String> a=new ArrayList<String>(Arrays.asList("-server","-prune=550","-dbcache=100","-printtoconsole=0"));
    for(String s:new String[]{"seed.nusachain.org","seednx.taobot.org","seedns.taobot.org"})
      try{ for(InetAddress n:InetAddress.getAllByName(s)) a.add("-addnode="+n.getHostAddress()); }catch(Exception e){}
    if(!on) return;
    try{ p=pb(this,"libnusacoind.so",a).start(); drain(p,new File(getFilesDir(),"start.log")); jaga(getApplicationContext(),p); }catch(Exception e){} }
  public void onDestroy(){ on=false; if(beat!=null) beat.interrupt(); if(wl!=null) wl.release(); }
}
