package cn.shuangtu.app;

import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.*;
import android.os.*;
import android.widget.Toast;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.*;

public final class PilotService extends VpnService {
    static volatile boolean manual, running, dual, preferred, capped, available;
    static volatile long wifiBytes, cellBytes, limit;
    static volatile int wifiMs, cellMs;
    static volatile String error;
    static final String STOP="cn.shuangtu.app.STOP";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService workers=Executors.newFixedThreadPool(2);
    private final long[] stats=new long[4];
    private ConnectivityManager cm;
    private Network wifi, cell;
    private boolean listening, video;
    private int votes, ticks;
    private final ConnectivityManager.NetworkCallback callback=new ConnectivityManager.NetworkCallback(){
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c){
            if(!listening)return;
            if(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))setCell(n);
            else if(n.equals(cell))setCell(null);
        }
        @Override public void onLost(Network n){if(n.equals(cell))setCell(null);}
    };

    private void setCell(Network n){
        if(java.util.Objects.equals(cell,n))return;
        cell=n;
        available=n!=null;
        preferred=available&&manual;
        votes=cellMs=0;
        if(running){
            Relay.path(available?n.getNetworkHandle():0,preferred);
            setUnderlyingNetworks(available?new Network[]{wifi,n}:new Network[]{wifi});
        }
    }
    private void releaseCell(){
        if(listening){
            listening=false;
            cm.unregisterNetworkCallback(callback);
        }
        setCell(null);
    }

    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||STOP.equals(i.getAction())){end();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        cm=getSystemService(ConnectivityManager.class);
        dual=i.getBooleanExtra("dual",false);
        manual=dual&&i.getBooleanExtra("manual",false);
        video=i.getBooleanExtra("video",false);
        limit=Math.max(1,Math.min(2048,i.getIntExtra("mb",100)))*1048576L;
        preferred=available=capped=false;
        wifiMs=cellMs=ticks=votes=0;
        wifiBytes=cellBytes=0;
        error=null;
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("run","运行状态",NotificationManager.IMPORTANCE_LOW));
        startForeground(7,notification());
        try{
            wifi=Prefs.wifi(this);
            if(wifi==null){fail("请先连接 Wi-Fi 并完成校园网认证");return START_NOT_STICKY;}
            Builder b=new Builder().setSession("双途").setMtu(1500).setMetered(dual)
                .setUnderlyingNetworks(new Network[]{wifi}).setConfigureIntent(open())
                .addAddress("10.83.0.1",30).addAddress("fd83:11::1",128)
                .addDnsServer("10.83.0.2").addRoute("0.0.0.0",0).addRoute("::",0);
            int count=0;
            for(String pkg:Prefs.apps(Prefs.of(this))){
                if(pkg.equals(getPackageName()))continue;
                try{b.addAllowedApplication(pkg);count++;}catch(PackageManager.NameNotFoundException ignored){}
            }
            if(count==0){fail("请先选择游戏或视频应用");return START_NOT_STICKY;}
            try(ParcelFileDescriptor tun=b.establish()){
                if(tun==null||!Relay.start(tun.getFd(),wifi.getNetworkHandle(),video,limit)){
                    fail("本地转发启动失败");return START_NOT_STICKY;
                }
                running=true;
            }
            if(dual){
                try{
                    cm.requestNetwork(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(),callback,main);
                    listening=true;
                }catch(RuntimeException ignored){toast("系统未允许双网并用，继续使用 Wi-Fi");}
            }
            main.post(tick);
        }catch(Exception|LinkageError e){fail("请检查 VPN 授权及网络状态后重试");}
        return START_NOT_STICKY;
    }

    // One TCP handshake, no application payload. Only compare like-for-like samples.
    private static int probe(Network n){
        if(n==null)return 0;
        try(Socket s=n.getSocketFactory().createSocket()){
            long start=SystemClock.elapsedRealtime();
            s.connect(new InetSocketAddress("223.5.5.5",443),1300);
            return (int)Math.max(1,SystemClock.elapsedRealtime()-start);
        }catch(Exception e){return -1;}
    }
    private void sample(){
        Network w=wifi,c=cell;
        CompletableFuture.supplyAsync(()->probe(w),workers)
            .thenCombine(CompletableFuture.supplyAsync(()->probe(c),workers),(a,b)->new int[]{a,b})
            .thenAccept(pair->main.post(()->{
                if(!running||wifi!=w||cell!=c)return;
                wifiMs=pair[0];cellMs=pair[1];
                if(c==null||manual)return;
                boolean better=cellMs>0&&(wifiMs<0||(wifiMs>=90&&wifiMs-cellMs>35));
                boolean recover=cellMs<0||(wifiMs>0&&(wifiMs<65||wifiMs<=cellMs+10));
                votes=(preferred?recover:better)?votes+1:0;
                if(votes>=2){
                    preferred=!preferred;votes=0;
                    Relay.path(c.getNetworkHandle(),preferred);
                }
            }));
    }
    private void read(boolean finish){
        Relay.stats(stats,finish);
        cellBytes+=stats[2];wifiBytes+=stats[3];
        if(stats[0]!=0&&!capped){
            capped=true;
            if(!finish)releaseCell();
        }
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            if(!running)return;
            if(!wifi.equals(Prefs.wifi(PilotService.this))){
                fail("Wi-Fi 已改变，已停止并恢复系统联网");return;
            }
            read(false);
            if(stats[1]!=0){fail("本地转发中断，已恢复系统联网");return;}
            if(ticks%(video?6:3)==0)sample();
            if(ticks++%3==0)getSystemService(NotificationManager.class).notify(7,notification());
            main.postDelayed(this,1000);
        }
    };
    private PendingIntent open(){
        return PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notification(){
        Intent stop=new Intent(this,PilotService.class).setAction(STOP);
        return new Notification.Builder(this,"run").setSmallIcon(R.drawable.ic_status)
            .setContentTitle("双途 · "+(video?"视频模式":"游戏模式")+(capped?" · 已达上限":preferred?" · 移动优先":" · Wi-Fi 优先"))
            .setContentText("Wi-Fi  "+Prefs.bytes(wifiBytes)+"     移动数据  "+Prefs.bytes(cellBytes))
            .setContentIntent(open()).setOnlyAlertOnce(true).setOngoing(true).setShowWhen(false)
            .addAction(new Notification.Action.Builder(null,"停止",PendingIntent.getService(this,2,stop,PendingIntent.FLAG_IMMUTABLE)).build()).build();
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void fail(String s){error=s;toast(s);end();}
    private void end(){
        main.removeCallbacksAndMessages(null);
        releaseCell();
        if(running){read(true);running=false;}
        wifi=null;
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onRevoke(){main.post(this::end);}
    @Override public void onDestroy(){if(running)end();workers.shutdownNow();super.onDestroy();}
}
