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
    final Socket socket = new Socket();
    final ArrayBlockingQueue<byte[]> events = new ArrayBlockingQueue<>(512);
    volatile boolean closed;
    Thread sender;

    Link(Main owner, String address, String code) {
        this.owner=owner;
        this.address=address;
        fingerprint=code.substring(0,24);
        pin=code.length()==32?code.substring(24):"--------";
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

    void send(int op,int x,int y) {
        if(!closed && !events.offer(ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte)op).putInt(x).putInt(y).array())) close();
    }
    void close() {
        closed=true;
        if(sender!=null) sender.interrupt();
        try {socket.close();} catch(IOException ignored){}
    }
    void start() {
        new Thread(()->{
            String error="连接已中断，请检查电脑状态";
            try {
                socket.connect(new InetSocketAddress(address,39861),5500);
                socket.setSoTimeout(12000);
                socket.setTcpNoDelay(true);
                SSLContext ctx=SSLContext.getInstance("TLS");
                ctx.init(null,new TrustManager[]{this},null);
                SSLSocket tls=(SSLSocket)ctx.getSocketFactory().createSocket(socket,address,39861,true);
                tls.setEnabledProtocols(new String[]{"TLSv1.2"});
                tls.startHandshake();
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
                out.writeByte(1); out.writeBytes(pin); out.write(secret);
                int result=in.readUnsignedByte();
                if(result!=1) {
                    error=result==2?"电脑暂停或正在使用":"配对失败，请在电脑端重新生成配对码或解除旧绑定";
                    return;
                }
                prefs.edit().putString("address",address).putString("id",fingerprint).apply();
                sender=new Thread(()->{
                    try {while(!closed) out.write(events.take());}
                    catch(Exception ignored){close();}
                },"remote-input");
                sender.start();
                while(!closed) {
                    int n=Integer.reverseBytes(in.readInt());
                    if(n<0 || n>8000000) throw new IOException();
                    if(n==0){send(0,0,0);continue;}
                    byte[] buf=new byte[n]; in.readFully(buf);
                    BitmapFactory.Options opt=new BitmapFactory.Options();
                    opt.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(buf,0,n,opt);
                    if(opt.outWidth>1920 || opt.outHeight>1200) throw new IOException();
                    opt.inJustDecodeBounds=false;
                    Bitmap image=BitmapFactory.decodeByteArray(buf,0,n,opt);
                    if(image==null) throw new IOException();
                    owner.runOnUiThread(()->{
                        if(owner.link==this && !closed) {owner.frame(image);send(0,0,0);}
                    });
                }
            } catch(SSLHandshakeException ex){error="无法确认电脑身份，请核对地址和配对码";}
            catch(SocketTimeoutException | ConnectException | UnknownHostException | NoRouteToHostException e){
                error="连接超时或不可达，请检查地址、电脑端和网络";
            } catch(Exception ignored){}
            finally {
                close();
                String reason=error;
                owner.runOnUiThread(()->{if(owner.link==this) owner.finishLink(reason);});
            }
        },"remote-frames").start();
    }
}
