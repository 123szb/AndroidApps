using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Runtime.InteropServices;
using System.Collections.Generic;
using System.Net.Sockets;
using System.Windows.Forms;
using System.Threading;

class Desktop {
    [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
    [DllImport("user32.dll")] static extern void keybd_event(byte key,byte scan,int flags,UIntPtr extra);
    [DllImport("user32.dll")] static extern void mouse_event(int flags,int x,int y,int data,UIntPtr extra);
    [DllImport("user32.dll")] static extern uint MapVirtualKey(uint key,uint type);
    // INPUT union offsets for Windows x64. Send text without changing the clipboard or IME.
    [StructLayout(LayoutKind.Explicit,Size=40)]
    struct UnicodeInput {
        [FieldOffset(0)] public int type;
        [FieldOffset(10)] public ushort scan;
        [FieldOffset(12)] public int flags;
    }
    [DllImport("user32.dll")] static extern uint SendInput(uint count,UnicodeInput[] events,int size);
    static void TypeUnit(int unit) {
        if(unit<32 || unit>65535 || IntPtr.Size!=8) return;
        var down=new UnicodeInput {type=1,scan=(ushort)unit,flags=4};
        var up=down; up.flags=6;
        SendInput(2,new[]{down,up},40);
    }
    // There is one Windows input state. Releasing or disconnecting one client
    // must not release a modifier or mouse button still held by the other.
    static readonly object inputGate=new object();
    static readonly int[] heldKeys=new int[256],heldButtons=new int[33];
    readonly HashSet<byte> keys=new HashSet<byte>();
    readonly HashSet<int> buttons=new HashSet<int>();
    static void Key(byte k,bool down) {
        bool extended=(k>=33 && k<=40)||k==45||k==46||k==91||k==111||k==163||k==165;
        keybd_event(k,(byte)MapVirtualKey(k,0),(down?0:2)|(extended?1:0),UIntPtr.Zero);
    }
    static void Mouse(int flags,int data=0) { mouse_event(flags,0,0,data,UIntPtr.Zero); }
    static int PixelCenter(int value,int size){
        long pixel=Math.Min(65535,Math.Max(0,value))*(size-1L)/65535;
        return (int)((pixel*65536+32768)/size);
    }
    void Input(int op,int x,int y) {
        switch(op) {
            case 1:
                var b=Screen.PrimaryScreen.Bounds;
                // Send a real MOVE | ABSOLUTE event. Warping Cursor.Position
                // alone can leave the Windows taskbar's hover state unchanged.
                mouse_event(0x8001,PixelCenter(x,b.Width),PixelCenter(y,b.Height),0,UIntPtr.Zero);
                break;
            case 2: if(x!=0||y!=0)mouse_event(1,x,y,0,UIntPtr.Zero); break;
            case 3:
                if(x!=2 && x!=8 && x!=32) break;
                if(y!=0){if(buttons.Add(x) && ++heldButtons[x]==1)Mouse(x);}
                else if(buttons.Remove(x) && --heldButtons[x]==0)Mouse(x*2);
                break;
            case 4: Mouse(2048,y); break;
            case 5:
                if(x<8||x>254) break;
                if(y!=0){if(keys.Add((byte)x))heldKeys[x]++; Key((byte)x,true);}
                else if(keys.Remove((byte)x) && --heldKeys[x]==0)Key((byte)x,false);
                break;
            case 6: Release(); break;
            case 7: TypeUnit(x); break;
            default: throw new InvalidDataException();
        }
    }
    void Release() {
        foreach(byte k in keys)if(--heldKeys[k]==0)Key(k,false);
        foreach(int b in buttons)if(--heldButtons[b]==0)Mouse(b*2);
        keys.Clear(); buttons.Clear();
    }
    static void Frames(Stream stream,AutoResetEvent next,Video encoder) {
        var bounds=Screen.PrimaryScreen.Bounds;
        double scale=Math.Min(1,Math.Min(1920.0/bounds.Width,1200.0/bounds.Height));
        var size=new Size((int)(bounds.Width*scale),(int)(bounds.Height*scale));
        var writer=new BinaryWriter(stream);
        using(var frame=new Bitmap(bounds.Width,bounds.Height,PixelFormat.Format24bppRgb))
        using(var g=Graphics.FromImage(frame))
        using(var small=new Bitmap(size.Width,size.Height,PixelFormat.Format24bppRgb))
        using(var draw=Graphics.FromImage(small))
        using(var buf=new MemoryStream()) {
            byte[] last=null;
            while(next.WaitOne(10000)) {
                g.CopyFromScreen(bounds.Location,Point.Empty,bounds.Size);
                Cursors.Default.Draw(g,new Rectangle(Cursor.Position,Cursors.Default.Size));
                draw.DrawImage(frame,0,0,size.Width,size.Height);
                buf.SetLength(0); small.Save(buf,ImageFormat.Jpeg);
                var data=buf.GetBuffer(); int len=(int)buf.Length;
                bool same=last!=null && last.Length==len;
                if(same) for(int i=0;i<len;i++) if(last[i]!=data[i]){ same=false; break; }
                encoder.ReportPrivacy(writer);
                writer.Write(same?0:len);
                if(!same){ writer.Write(data,0,len); last=buf.ToArray(); }
                Thread.Sleep(same?110:35);
            }
        }
    }
    public static void Run(TcpClient c,Stream stream,BinaryReader r,bool video,bool reverse,Func<int,int> privacy) {
        var input=new Desktop();
        var next=new AutoResetEvent(true);
        var ahead=new Semaphore(16,16);
        var encoder=new Video();
        var worker=new Thread(delegate() {
            try{ if(video)encoder.Run(stream,ahead,reverse);else Frames(stream,next,encoder); } catch(Exception ex){System.Diagnostics.Debug.WriteLine(ex);}
            finally{ c.Close(); }
        }){IsBackground=true};
        worker.Start();
        try {
            while(true) {
                int op=r.ReadByte(), x=r.ReadInt32(), y=r.ReadInt32();
                if(op==0){
                    if(x==-63)encoder.SetPrivacy(privacy(y));
                    else if(video)encoder.Configure(x,y);
                    if(video)ahead.Release();else next.Set();
                }else lock(inputGate)input.Input(op,x,y);
            }
        } finally {
            lock(inputGate)input.Release();
            c.Close(); next.Set();
            try { ahead.Release(); } catch(SemaphoreFullException){}
            if(worker.Join(800)) {next.Dispose();ahead.Dispose();}
        }
    }
}
