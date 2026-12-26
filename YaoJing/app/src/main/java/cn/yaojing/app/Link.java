package cn.yaojing.app;

import android.content.SharedPreferences;
import android.graphics.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.*;
import java.security.cert.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

final class Link implements X509TrustManager {
    final Main owner;
    final String address, fingerprint, pin;
    volatile Socket socket = new Socket();
    volatile ServerSocket listener;
    boolean reverse,auto,scanned;
    int width,height;
    final ArrayBlockingQueue<byte[]> events = new ArrayBlockingQueue<>(512);
    volatile boolean closed;
    Thread sender;

    Link(Main owner, String address, String code) {
        this.owner=owner;
        this.address=address;
        fingerprint=code.substring(0,24);
        pin=code.length()==32?code.substring(24):"AUTO----";
    }

    public void checkServerTrusted(X509Certificate[] chain,String auth) throws CertificateException {
        if(chain==null || chain.length==0) throw new CertificateException();
        chain[0].checkValidity();
        try {
            byte[] hash=MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
            StringBuilder id=new StringBuilder();
            for(int i=0;i<12;i++) id.append(String.format(java.util.Locale.ROOT,"%02X",hash[i]&255));
            if(!fingerprint.contentEquals(id)) throw new CertificateException("电脑身份不匹配");
        } catch(NoSuchAlgorithmException e) { throw new CertificateException(e); }
    }
    public void checkClientTrusted(X509Certificate[] chain,String auth) throws CertificateException {
        throw new CertificateException();
    }
    public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}

    volatile int privacy=-1;
    private final java.util.concurrent.atomic.AtomicInteger request=new java.util.concurrent.atomic.AtomicInteger();
    private volatile long pollAfter;
    void setPrivacy(boolean on){
        request.set(on?1:2);
    }
    // Reuse one normal frame ACK, so polling cannot inflate the send window.
    void ack(int rate,int quality){
        int action=request.getAndSet(0);
        long now=System.nanoTime();
        if(action!=0 || now>=pollAfter){
            pollAfter=now+800_000_000L;
            send(0,-63,action);
        }else send(0,rate,quality);
    }
    void readPrivacy(DataInputStream in) throws IOException {
        int state=Integer.reverseBytes(in.readInt());
        if(state<0||state>2)throw new IOException();
        privacy=state;
    }
    volatile long lastInput;
    void send(int op,int x,int y) {
        if(op>0&&op!=6)lastInput=System.nanoTime();
        if(!closed && !events.offer(ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte)op).putInt(x).putInt(y).array())) close();
    }
    // One queue entry per utterance, with the existing 9-byte Windows input records.
    boolean typeText(String text){
        if(closed||text.isEmpty()||text.length()>2048)return false;
        ByteBuffer packet=ByteBuffer.allocate(9*text.length()).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=0;i<text.length();i++){
            char ch=text.charAt(i);
            packet.put((byte)7).putInt(Character.isISOControl(ch)?' ':ch).putInt(0);
        }
        lastInput=System.nanoTime();
        return events.offer(packet.array());
    }
    // Text contains multiple 9-byte records. Preserve each packet's full byte
    // count and ordering even if it crosses the normal input batch boundary.
    void writePending(OutputStream out,byte[] batch) throws IOException,InterruptedException {
        byte[] next=events.take();
        int used=0;
        do{
            if(next.length>batch.length-used){
                if(used>0)out.write(batch,0,used);
                out.write(next);
                return;
            }
            System.arraycopy(next,0,batch,used,next.length);
            used+=next.length;
        }while(used<batch.length&&(next=events.poll())!=null);
        out.write(batch,0,used);
    }
    void close() {
        closed=true;
        if(sender!=null) sender.interrupt();
        try {if(listener!=null)listener.close();} catch(IOException ignored){}
        try {socket.close();} catch(IOException ignored){}
    }
    String discover() throws Exception {
        byte[] secret=Base64.decode(owner.prefs.getString("phone."+fingerprint,""),Base64.DEFAULT);
        if(secret.length!=32)return "";
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(secret);
        StringBuilder hex=new StringBuilder();
        for(byte b:digest)hex.append(String.format(java.util.Locale.ROOT,"%02X",b&255));
        javax.crypto.Mac mac=javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(hex.toString().getBytes("US-ASCII"),"HmacSHA256"));
        byte[] nonce=new byte[16];new SecureRandom().nextBytes(nonce);
        byte[] query=ByteBuffer.allocate(48).put(nonce).put(mac.doFinal(nonce)).array();
        try(DatagramSocket udp=new DatagramSocket()){
            udp.setBroadcast(true);
            for(int i=0;i<2&&!closed;i++){
                udp.send(new DatagramPacket(query,query.length,InetAddress.getByName("255.255.255.255"),39861));
                udp.setSoTimeout(500);
                byte[] buf=new byte[512];
                DatagramPacket p=new DatagramPacket(buf,buf.length);
                try{udp.receive(p);}catch(SocketTimeoutException timeout){continue;}
                int end=p.getLength()-32;
                if(end<=16||!java.util.Arrays.equals(nonce,java.util.Arrays.copyOf(buf,16)))continue;
                mac.update(buf,0,end);
                if(MessageDigest.isEqual(mac.doFinal(),java.util.Arrays.copyOfRange(buf,end,end+32)))
                    return new String(buf,16,end-16,"US-ASCII");
            }
        }
        return "";
    }
    // Keep socket pointing at the raw transport. Closing TLS on the UI thread writes a close alert.
    SSLSocket connectSaved(SSLContext ctx) throws Exception {
        java.util.Set<String> tried=new java.util.LinkedHashSet<>();
        Exception last=new NoRouteToHostException();
        String cached=scanned?address:address+","+owner.prefs.getString("alternates","");
        String fresh="";
        for(int pass=0;pass<(scanned?1:3)&&!closed;pass++){
            if(pass==1){
                try{fresh=discover();}catch(Exception unavailable){fresh="";}
            }
            boolean v6=pass!=2;
            String list=pass==0?cached:pass==1?fresh:fresh+","+cached;
            for(String ip:list.split(",")){
                if(closed)throw new IOException();
                if(ip.contains(":")!=v6||!android.net.InetAddresses.isNumericAddress(ip))continue;
                String host=android.net.InetAddresses.parseNumericAddress(ip).getHostAddress();
                if(!tried.add(host))continue;
                try{
                    socket=new Socket();
                    if(closed)throw new IOException();
                    socket.connect(new InetSocketAddress(host,39861),1500);
                    socket.setSoTimeout(3500);
                    SSLSocket secure=(SSLSocket)ctx.getSocketFactory().createSocket(socket,host,39861,true);
                    secure.setEnabledProtocols(new String[]{"TLSv1.2"});
                    secure.startHandshake();
                    return secure;
                }catch(IOException ex){last=ex;socket.close();}
            }
        }
        throw last;
    }
    void start() {
        new Thread(()->{
            String error="连接已中断，请检查电脑状态";
            try {
                SSLContext ctx=SSLContext.getInstance("TLS");
                ctx.init(null,new TrustManager[]{this},null);
                String connected=address;
                SSLSocket tls=null;
                if(auto||scanned){
                    tls=connectSaved(ctx);
                    connected=socket.getInetAddress().getHostAddress();
                }
                else if(reverse){
                    listener=new ServerSocket();
                    try{
                        listener.setReuseAddress(true);
                        listener.bind(new InetSocketAddress(InetAddress.getByName(address),39862),2);
                        listener.setSoTimeout(35000);
                        if(closed)return;
                        socket=listener.accept();
                        if(closed)return;
                    }finally{listener.close();}
                }else socket.connect(new InetSocketAddress(address,39861),5500);
                socket.setSoTimeout(12000);
                socket.setTcpNoDelay(true);
                if(tls==null){
                    tls=(SSLSocket)ctx.getSocketFactory().createSocket(socket,address,39861,true);
                    tls.setEnabledProtocols(new String[]{"TLSv1.2"});
                    tls.startHandshake();
                }
                if(closed)return;
                SharedPreferences prefs=owner.prefs;
                String key="phone."+fingerprint;
                byte[] secret=new byte[32];
                if(prefs.contains(key)) secret=Base64.decode(prefs.getString(key,""),Base64.DEFAULT);
                else {
                    new SecureRandom().nextBytes(secret);
                    if(!prefs.edit().putString(key,Base64.encodeToString(secret,Base64.NO_WRAP)).commit()) throw new IOException();
                }
                DataInputStream in=new DataInputStream(new BufferedInputStream(tls.getInputStream()));
                DataOutputStream out=new DataOutputStream(tls.getOutputStream());
                out.writeByte(2); out.writeBytes(pin); out.write(secret);
                int result=in.readUnsignedByte();
                if(result!=1) {
                    error=result==2?"电脑暂停或正在使用":"配对失败，请在电脑端重新生成配对码或解除旧绑定";
                    return;
                }
                if(!reverse){
                    SharedPreferences.Editor save=prefs.edit().putString("address",connected).putString("id",fingerprint);
                    if(scanned)save.putString("alternates",address);
                    save.apply();
                }
                sender=new Thread(()->{
                    try {
                        // No batching timer. Drain only what is already waiting, preserving
                        // relative samples, button boundaries and the number of frame ACKs.
                        byte[] batch=new byte[9*64];
                        while(!closed)writePending(out,batch);
                    }
                    catch(Exception ignored){close();}
                },"remote-input");
                sender.start();
                while(!closed) {
                    int n=Integer.reverseBytes(in.readInt());
                    if(n==-63){readPrivacy(in);continue;}
                    if(n==-61){
                        int size=Integer.reverseBytes(in.readInt());
                        if(size<0||size>400)throw new IOException();
                        byte[] ips=new byte[size];in.readFully(ips);
                        if(!closed)prefs.edit().putString("alternates",new String(ips,"US-ASCII")).apply();
                        continue;
                    }
                    if(n==-60){
                        width=Integer.reverseBytes(in.readInt());height=Integer.reverseBytes(in.readInt());
                        if(width<1||height<1||width>4096||height>4096)throw new IOException();
                        CompletableFuture<StreamView> next=new CompletableFuture<>();
                        owner.runOnUiThread(()->{
                            if(owner.link==this&&!closed){owner.frame(null);next.complete(owner.video);}
                        });
                        next.get(4,TimeUnit.SECONDS).decode(in);
                        return;
                    }
                    if(n<0 || n>8000000) throw new IOException();
                    if(n==0){ack(0,0);continue;}
                    byte[] buf=new byte[n]; in.readFully(buf);
                    BitmapFactory.Options opt=new BitmapFactory.Options();
                    opt.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(buf,0,n,opt);
                    if(opt.outWidth>1920 || opt.outHeight>1200) throw new IOException();
                    opt.inJustDecodeBounds=false;
                    Bitmap image=BitmapFactory.decodeByteArray(buf,0,n,opt);
                    if(image==null) throw new IOException();
                    owner.runOnUiThread(()->{
                        if(owner.link==this && !closed) {owner.frame(image);ack(0,0);}
                    });
                }
            } catch(SSLHandshakeException ex){error="无法确认电脑身份，请核对地址和配对码";}
            catch(SocketTimeoutException | ConnectException | UnknownHostException | NoRouteToHostException e){
                error=scanned?"IPv6 直连超时，请确认两端网络支持 IPv6 并重新扫码":"连接超时或不可达，请检查地址、电脑端和网络";
            } catch(Exception failure){android.util.Log.w("YaoJingFrame",failure.getClass().getSimpleName());}
            finally {
                close();
                String reason=error;
                owner.runOnUiThread(()->{if(owner.link==this) owner.finishLink(reason);});
            }
        },"remote-frames").start();
    }
}
