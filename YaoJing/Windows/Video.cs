using System;
using System.Diagnostics;
using System.IO;
using System.Threading;
using System.Windows.Forms;

class Video {
    volatile int requested=12000+99;
    volatile bool report;
    int echo;
    volatile bool reportMotion;
    System.Drawing.Point previousPointer;
    int lastMotion;
    bool notified;
    // Sample on the video thread. Only an activity marker goes on the wire.
    // One every 100 ms keeps the client's 400 ms low-latency window open.
    bool PointerMoved(){
        if(!reportMotion)return false;
        int now=Environment.TickCount;
        if(notified && unchecked((uint)(now-lastMotion))<100)return false;
        var point=Cursor.Position;
        if(point==previousPointer)return false;
        previousPointer=point;
        lastMotion=now;notified=true;
        return true;
    }
    int privacyStatus=-1;
    // Only send this extension to clients that requested it in a frame ACK.
    public void SetPrivacy(int status){Interlocked.Exchange(ref privacyStatus,status);}
    public void ReportPrivacy(BinaryWriter writer){
        int value=Interlocked.Exchange(ref privacyStatus,-1);
        if(value>=0){writer.Write(-63);writer.Write(value);}
    }

    public void Configure(int rate,int percent) {
        if(rate==-64 && percent==1){
            if(!reportMotion){previousPointer=Cursor.Position;reportMotion=true;}
            return;
        }
        // An optional timing marker replaces a single profile ACK. Older
        // clients never request it and see exactly the original frame format.
        if(rate==-62){Interlocked.Exchange(ref echo,percent);return;}
        if((rate==60 || rate==120 || rate==144) && (percent==100 || percent==75 || percent==50)) {
            requested=rate*100+percent-1;
            report=true;
        }
    }
    public static readonly string Tool=Path.Combine(Application.StartupPath,"ffmpeg.exe");
    public void Run(Stream stream,Semaphore ahead,bool mobile) {
        var size=Screen.PrimaryScreen.Bounds.Size;
        var output=new BinaryWriter(stream);
        output.Write(-60);output.Write(size.Width);output.Write(size.Height);
        while(true) {
            int profile=requested;

            int fps=profile/100, percent=profile%100+1;
            int w=(size.Width*percent/100)&~1,h=(size.Height*percent/100)&~1;
            int rate=mobile?(fps==60?3:fps==120?5:6):(fps==60?6:fps==120?10:12);
            if(percent<100)rate=Math.Max(2,(rate*percent+50)/100);
            if(!Encode(output,ahead,profile,fps,percent,w,h,rate))return;
        }
    }
    bool Encode(BinaryWriter output,Semaphore ahead,int profile,int fps,int percent,int w,int h,int rate){
        // Poll DDA without a blocking idle-frame timeout on FFmpeg 7.1.
        // Choose one fresh sample per interval before scaling and encoding.
        // Never encode a burst of stale duplicates to fill a past time gap.
        string filter="select='isnan(prev_selected_t)+gt(floor(t*"+fps+"),floor(prev_selected_t*"+fps+"))',setpts=N/("+fps+"*TB)";
        if(percent!=100)filter+=",hwdownload,format=bgra,scale="+w+":"+h+":flags=fast_bilinear,format=nv12";
        // Refresh the image over successive frames instead of sending a large
        // IDR every two seconds. Limit rate-control bursts to six frame budgets.
        int bufferBits=rate*1000000*6/fps;
        var start=new ProcessStartInfo(Tool,
            "-nostdin -hide_banner -loglevel error -filter_complex_threads 1 -filter_complex ddagrab=framerate=1440:draw_mouse=1,"+
            filter+" -r "+fps+" -fps_mode cfr -c:v h264_nvenc -preset p1 -tune ull -delay 0 -rc-lookahead 0 -zerolatency 1 -rc cbr -b:v "+rate+"M"+
            " -g "+(fps*2)+" -intra-refresh 1 -bufsize "+bufferBits+" -bf 0 -bsf:v h264_metadata=aud=insert -stats_mux_pre pipe:2 -stats_mux_pre_fmt YJ{size} -flush_packets 1 -f h264 pipe:1");
        bool announced=false;
        start.UseShellExecute=false;start.CreateNoWindow=true;start.RedirectStandardOutput=true;start.RedirectStandardError=true;
        using(var process=Process.Start(start)) {
            try {
                var source=process.StandardOutput.BaseStream;
                // The muxer reports each complete access unit length before writing
                // it. Read exactly that payload without waiting for the next AUD.
                byte[] packet=new byte[256*1024];
                while(true) {
                    string info=process.StandardError.ReadLine();
                    if(info==null)return false;
                    if(!info.StartsWith("YJ",StringComparison.Ordinal))continue;
                    int len;
                    if(!Int32.TryParse(info.Substring(2),out len)||len<5||len>4194304)return false;
                    if(profile!=requested)return true;
                    // Reserve a prefix for motion without a second TLS write.
                    if(len+8>packet.Length)packet=new byte[len+8];
                    for(int pos=8;pos<len+8;){
                        int n=source.Read(packet,pos,len+8-pos);
                        if(n==0)return false;
                        pos+=n;
                    }
                    if(!ahead.WaitOne(5000))return false;
                    if(!announced && report) {
                        output.Write(-61);output.Write(fps);output.Write(percent);output.Write(w);output.Write(h);output.Write(rate);
                        announced=true;
                    }
                    ReportPrivacy(output);
                    int stamp=Interlocked.Exchange(ref echo,0);
                    if(stamp!=0){output.Write(-62);output.Write(stamp);}
                    bool moved=PointerMoved();
                    if(moved){packet[0]=0xc0;packet[1]=packet[2]=packet[3]=0xff;} // -64 LE
                    packet[4]=(byte)len;packet[5]=(byte)(len>>8);
                    packet[6]=(byte)(len>>16);packet[7]=(byte)(len>>24);
                    output.Write(packet,moved?0:4,len+(moved?8:4));
                }
            } finally { if(!process.HasExited) process.Kill(); }
        }
    }
}
