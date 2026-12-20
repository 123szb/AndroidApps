using System;
using System.Diagnostics;
using System.IO;
using System.Threading;
using System.Windows.Forms;

class Video {
    volatile int requested=12000+99;
    volatile bool report;

    public void Configure(int rate,int percent) {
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
        // Sampling and encoder cadence are independent. Downscale before encoding,
        // preserving the full desktop and its aspect ratio.
        string filter="fps="+fps;
        if(percent!=100)filter+=",hwdownload,format=bgra,scale="+w+":"+h+":flags=fast_bilinear,format=nv12";
        var start=new ProcessStartInfo(Tool,
            "-nostdin -hide_banner -loglevel error -f lavfi -i ddagrab=framerate="+(fps==60?180:480)+":draw_mouse=1 "+
            "-vf "+filter+" -c:v h264_nvenc -preset p1 -tune ull -zerolatency 1 -rc cbr -b:v "+rate+"M"+
            " -g "+(fps*2)+" -bf 0 -bsf:v h264_metadata=aud=insert -flush_packets 1 -f h264 pipe:1");
        bool announced=false;
        start.UseShellExecute=false;start.CreateNoWindow=true;start.RedirectStandardOutput=true;
        using(var process=Process.Start(start)) {
            try {
                var source=process.StandardOutput.BaseStream;
                byte[] frame=new byte[8*1024*1024];
                int used=0,scan=5;
                while(true) {
                    int n=source.Read(frame,used,Math.Min(65536,frame.Length-used));
                    if(n==0) return false;
                    if(profile!=requested)return true;
                    if(!announced && report) {
                        output.Write(-61);output.Write(fps);output.Write(percent);output.Write(w);output.Write(h);output.Write(rate);
                        announced=true;
                    }
                    used+=n;
                    // AUD starts each access unit. Keep partial delimiters across pipe reads.
                    for(;scan<used;scan++) {
                        if(frame[scan]!=9 || frame[scan-1]!=1 || frame[scan-2]!=0 ||
                           frame[scan-3]!=0 || frame[scan-4]!=0) continue;
                        int len=scan-4;
                        if(!ahead.WaitOne(5000))return false;
                        // Write the length and payload together, avoiding a tiny TLS record for each frame.
                        byte[] packet=new byte[len+4];
                        packet[0]=(byte)len;packet[1]=(byte)(len>>8);
                        packet[2]=(byte)(len>>16);packet[3]=(byte)(len>>24);
                        Buffer.BlockCopy(frame,0,packet,4,len);
                        output.Write(packet);
                        used-=len;
                        Buffer.BlockCopy(frame,len,frame,0,used);
                        scan=4;
                    }
                }
            } finally { if(!process.HasExited) process.Kill(); }
        }
    }
}
