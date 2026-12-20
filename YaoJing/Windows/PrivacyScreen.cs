using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows.Forms;

// Lives only on the Windows UI thread and only during an authenticated session.
sealed class PrivacyScreen : IDisposable {
    readonly List<Cover> screens=new List<Cover>();
    readonly Timer keepAbove=new Timer {Interval=250};
    readonly string path;
    readonly Action emergency;
    readonly Hook keyboard,mouse;
    IntPtr keyHook,mouseHook;
    int modifiers;
    public volatile int Status; // 0 desktop, 1 shielded, 2 failed
    public bool Custom {get{return File.Exists(path);}}

    public PrivacyScreen(string dir,Action onEmergency){
        path=Path.Combine(dir,"wallpaper.png");
        emergency=onEmergency;
        keyboard=FilterKey;mouse=FilterMouse;
        keepAbove.Tick+=delegate {
            foreach(var w in screens){
                if(!w.Visible || w.WindowState==FormWindowState.Minimized)w.ShowCover();
                w.Raise();
            }
        };
    }
    public void Choose(string source){
        if(Status==1)return;
        if(source==null){File.Delete(path);return;}
        using(var pic=Image.FromFile(source)){
            if(pic.Width>16384 || pic.Height>16384 || (long)pic.Width*pic.Height>64000000)
                throw new InvalidDataException();
            double scale=Math.Min(1,4096.0/Math.Max(pic.Width,pic.Height));
            using(var copy=new Bitmap(Math.Max(1,(int)(pic.Width*scale)),Math.Max(1,(int)(pic.Height*scale)))){
                using(var g=Graphics.FromImage(copy)){
                    g.Clear(Color.FromArgb(12,24,44));
                    g.InterpolationMode=InterpolationMode.HighQualityBicubic;
                    g.DrawImage(pic,0,0,copy.Width,copy.Height);
                }
                string temp=path+".tmp";
                copy.Save(temp,System.Drawing.Imaging.ImageFormat.Png);
                if(File.Exists(path))File.Replace(temp,path,null);else File.Move(temp,path);
            }
        }
    }

    public void Start(){
        if(Status==1)return;
        try {
            using(var image=Custom?Image.FromFile(path):null){
                foreach(var screen in Screen.AllScreens){
                    var w=new Cover(screen.Bounds,image);
                    screens.Add(w);w.ShowCover();
                }
            }
            if(screens.Count==0)throw new InvalidOperationException();
            var mod=GetModuleHandle(null);
            keyHook=SetWindowsHookEx(13,keyboard,mod,0);
            mouseHook=SetWindowsHookEx(14,mouse,mod,0);
            if(keyHook==IntPtr.Zero || mouseHook==IntPtr.Zero)throw new InvalidOperationException();
            Status=1;
            keepAbove.Start();
        }catch(Exception){
            Stop();Status=2;
        }
    }
    public void Stop(){
        keepAbove.Stop();
        if(keyHook!=IntPtr.Zero)UnhookWindowsHookEx(keyHook);
        if(mouseHook!=IntPtr.Zero)UnhookWindowsHookEx(mouseHook);
        mouseHook=keyHook=IntPtr.Zero;modifiers=0;
        foreach(var w in screens)w.Dispose();
        screens.Clear();Status=0;
    }
    public void Dispose(){Stop();keepAbove.Dispose();}

    // Never retain keystrokes. Only track the two modifiers for local recovery.
    delegate IntPtr Hook(int n,IntPtr msg,IntPtr data);
    [DllImport("kernel32.dll",CharSet=CharSet.Unicode)] static extern IntPtr GetModuleHandle(string name);
    [DllImport("user32.dll")] static extern IntPtr SetWindowsHookEx(int id,Hook callback,IntPtr module,uint thread);
    [DllImport("user32.dll")] static extern bool UnhookWindowsHookEx(IntPtr hook);
    [DllImport("user32.dll")] static extern IntPtr CallNextHookEx(IntPtr h,int n,IntPtr msg,IntPtr data);
    IntPtr FilterMouse(int n,IntPtr msg,IntPtr data){
        if(n>=0 && (Marshal.ReadInt32(data,12)&1)==0)return new IntPtr(1);
        return CallNextHookEx(IntPtr.Zero,n,msg,data);
    }
    IntPtr FilterKey(int n,IntPtr msg,IntPtr data){
        if(n<0 || (Marshal.ReadInt32(data,8)&16)!=0)return CallNextHookEx(IntPtr.Zero,n,msg,data);
        int vk=Marshal.ReadInt32(data);
        bool down=(Marshal.ReadInt32(data,8)&128)==0;
        int bit=(vk==162||vk==163||vk==17)?1:(vk==164||vk==165||vk==18)?2:0;
        if(down)modifiers|=bit;else modifiers&=~bit;
        if(vk==123 && down && modifiers==3){modifiers=0;emergency();}
        return new IntPtr(1);
    }

    sealed class Cover : Form {
        [DllImport("user32.dll")] static extern bool SetWindowDisplayAffinity(IntPtr hwnd,uint flag);
        [DllImport("user32.dll")] static extern bool SetLayeredWindowAttributes(IntPtr hwnd,uint key,byte alpha,uint flags);
        [DllImport("user32.dll")] static extern bool SetWindowPos(IntPtr hwnd,IntPtr after,int x,int y,int w,int h,uint flags);
        protected override bool ShowWithoutActivation {get{return true;}}
        protected override CreateParams CreateParams {
            get {
                var p=base.CreateParams;
                // NOACTIVATE | LAYERED | TOOLWINDOW | TRANSPARENT: remote input
                // must hit the desktop, not the local wallpaper.
                p.ExStyle|=0x080800a0;
                return p;
            }
        }
        readonly Bitmap wallpaper;
        readonly Rectangle bounds;
        public Cover(Rectangle rect,Image source){
            bounds=rect;StartPosition=FormStartPosition.Manual;
            FormBorderStyle=FormBorderStyle.None;ShowInTaskbar=false;TopMost=true;
            AutoScaleMode=AutoScaleMode.None;Bounds=rect;BackColor=Color.Black;
            wallpaper=new Bitmap(rect.Width,rect.Height);
            using(var g=Graphics.FromImage(wallpaper)){
                if(source==null)Landscape(g,rect.Width,rect.Height);
                else{
                    float f=Math.Max((float)rect.Width/source.Width,(float)rect.Height/source.Height);
                    float w=source.Width*f,h=source.Height*f;
                    g.InterpolationMode=InterpolationMode.HighQualityBicubic;
                    g.DrawImage(source,(rect.Width-w)/2,(rect.Height-h)/2,w,h);
                }
            }
        }
        public void ShowCover(){
            if(!SetLayeredWindowAttributes(Handle,0,255,2) || !SetWindowDisplayAffinity(Handle,0x11))
                throw new InvalidOperationException();
            WindowState=FormWindowState.Normal;
            Show();Raise();Refresh();
        }
        public void Raise(){
            SetWindowPos(Handle,new IntPtr(-1),bounds.Left,bounds.Top,bounds.Width,bounds.Height,0x0010|0x0040);
        }
        protected override void OnPaintBackground(PaintEventArgs e){e.Graphics.DrawImageUnscaled(wallpaper,0,0);}
        protected override void Dispose(bool disposing){
            if(disposing && wallpaper!=null)wallpaper.Dispose();
            base.Dispose(disposing);
        }
        // Original landscape, rendered locally at the monitor's native resolution.
        static void Landscape(Graphics g,int width,int height){
            g.SmoothingMode=SmoothingMode.AntiAlias;
            float w=width,h=height,u=Math.Min(w,h),sun=w*.66f;
            var rnd=new Random(71);
            using(var sky=new LinearGradientBrush(new PointF(0,0),new PointF(0,h*.66f),
                    Color.FromArgb(10,19,50),Color.FromArgb(254,183,152))){
                sky.InterpolationColors=new ColorBlend{
                    Colors=new[]{Color.FromArgb(11,19,49),Color.FromArgb(40,65,112),Color.FromArgb(118,125,172),Color.FromArgb(254,183,152)},
                    Positions=new[]{0f,.47f,.79f,1f}};
                g.FillRectangle(sky,0,0,w,h*.66f);
            }
            for(int i=0;i<220;i++){
                float x=(float)rnd.NextDouble()*w,y=(float)rnd.NextDouble()*h*.4f;
                float d=(float)(.0004+rnd.NextDouble()*.0013)*u;
                using(var b=new SolidBrush(Color.FromArgb(rnd.Next(35,155),Color.White)))g.FillEllipse(b,x,y,d,d);
            }
            for(int j=27;j>0;j--){
                float r=(.054f+j*.0045f)*u;
                using(var glow=new SolidBrush(Color.FromArgb(3,255,196,151)))g.FillEllipse(glow,sun-r,h*.39f-r,r*2,r*2);
            }
            using(var disk=new SolidBrush(Color.FromArgb(255,236,206)))
                g.FillEllipse(disk,sun-u*.054f,h*.39f-u*.054f,u*.108f,u*.108f);
            Color[] ridges={Color.FromArgb(104,108,157),Color.FromArgb(72,89,140),Color.FromArgb(46,66,113),Color.FromArgb(23,45,82)};
            for(int j=0;j<4;j++){
                var pts=new PointF[515];
                for(int i=0;i<=512;i++){
                    double x=i/512.0;
                    double y=.545+.043*j-.23*Math.Abs(x-.63)+.027*Math.Sin(15*x+2*j)+.013*Math.Sin(36*x+j)+.004*Math.Cos(98*x)+.003*rnd.NextDouble();
                    pts[i]=new PointF((float)x*w,(float)y*h);
                }
                pts[513]=new PointF(w,h);pts[514]=new PointF(0,h);
                using(var b=new SolidBrush(ridges[j]))g.FillPolygon(b,pts);
            }
            using(var lake=new LinearGradientBrush(new PointF(0,h*.66f),new PointF(0,h+1),
                    Color.FromArgb(79,105,146),Color.FromArgb(8,19,43)))g.FillRectangle(lake,0,h*.66f,w,h);
            for(int i=0;i<460;i++){
                float v=(float)rnd.NextDouble(),y=h*(.66f+.34f*v);
                float x=sun+(float)(rnd.NextDouble()-.5)*(.08f+.26f*v)*u;
                using(var pen=new Pen(Color.FromArgb((int)((1-v)*rnd.Next(8,85)),255,210,186),Math.Max(1,u*.0009f)))
                    g.DrawLine(pen,x,y,x+(float)rnd.NextDouble()*u*.047f,y);
            }
        }
    }
}
