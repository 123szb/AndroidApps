package cn.qingluo.probe;

import android.app.Activity;
import android.os.Bundle;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.widget.TextView;
import android.util.Log;
import java.net.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;

// Only installed in a disposable emulator. No arbitrary targets or user data.
public class Probe extends Activity {
    private TextView output;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        output=new TextView(this);output.setPadding(35,150,20,0);output.setTextSize(17);
        setContentView(output);
        if(!android.os.Build.MODEL.contains("sdk_gphone")) {output.setText("Emulator only");return;}
        ConnectivityManager cm=getSystemService(ConnectivityManager.class);
        NetworkCapabilities cap=cm.getNetworkCapabilities(cm.getActiveNetwork());
        String tag=getIntent().getStringExtra("run");
        if(tag==null)tag="default";
        final String run=tag;
        log(run,"vpn",String.valueOf(cap!=null && cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN)));
        ExecutorService pool=Executors.newFixedThreadPool(5);
        boolean bulk=getIntent().getBooleanExtra("bulk",false);
        String bulkAddress=getIntent().getBooleanExtra("bulk6",false)?"fec0::2":"10.0.2.2";
        for(String address:new String[]{"10.0.2.2","fec0::2"}) {
            test(pool,run,"tcp "+address,()->tcp(address,bulk && address.equals(bulkAddress)));
            test(pool,run,"udp "+address,()->udp(address));
        }
        test(pool,run,"dns",()->Arrays.toString(Arrays.stream(InetAddress.getAllByName("example.com")).map(
            a->a instanceof Inet6Address ? "AAAA": a.getHostAddress().startsWith("198.19.")?"alias":"A").toArray()));
        if(getIntent().getBooleanExtra("web",false))test(pool,run,"HTTPS",()->{
            HttpURLConnection con=(HttpURLConnection)new URL("https://example.com/").openConnection();
            con.setConnectTimeout(5000);con.setReadTimeout(5000);con.setRequestMethod("HEAD");
            try{return Integer.toString(con.getResponseCode());}finally{con.disconnect();}
        });
        pool.shutdown();
    }
    interface Work {String get() throws Exception;}
    private void log(String tag,String name,String value){
        String s=tag+" "+name+" "+value;
        Log.i("PilotProbe",s);runOnUiThread(()->output.append(s+"\n"));
    }
    private void test(ExecutorService pool,String tag,String name, Work work){
        pool.execute(()->{try{log(tag,name,work.get());}
            catch(Exception err){log(tag,name,err.getClass().getSimpleName());}});
    }
    private String tcp(String address,boolean bulk) throws Exception{
        try(Socket s=new Socket()) {
            s.connect(new InetSocketAddress(address,18761),3500);
            s.setSoTimeout(3500);
            s.getOutputStream().write((bulk?"bulk":"ping").getBytes(StandardCharsets.UTF_8));
            InputStream in=s.getInputStream();
            if(bulk){
                byte[] buf=new byte[16384];int n,total=0;
                try{while((n=in.read(buf))>0)total+=n;}catch(IOException ignored){}
                return "bytes="+total;
            }
            byte[] buf=new byte[9]; new DataInputStream(in).readFully(buf);return new String(buf,StandardCharsets.UTF_8);
        }
    }
    private String udp(String address)throws Exception{
        try(DatagramSocket s=new DatagramSocket()){
            s.connect(InetAddress.getByName(address),18761);s.setSoTimeout(2800);
            s.send(new DatagramPacket("ping".getBytes(StandardCharsets.UTF_8),4));
            DatagramPacket reply=new DatagramPacket(new byte[32],32);s.receive(reply);
            return new String(reply.getData(),0,reply.getLength(),StandardCharsets.UTF_8);
        }
    }
}
