using System;
using System.Drawing;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Authentication;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;
using System.Linq;

[assembly:System.Reflection.AssemblyVersion("0.4.1.0")]
class Host : Form {
    const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
    static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"YaoJing");
    static readonly string Device = Path.Combine(Dir,"phone");
    static readonly string Target = Path.Combine(Dir,"reverse-ipv6");
    volatile string destination;
    readonly X509Certificate2 cert;
    readonly NotifyIcon tray = new NotifyIcon();
    readonly Label state = new Label();
    readonly TextBox addresses = new TextBox(), code = new TextBox();
    readonly object gate = new object();
    readonly Semaphore slots = new Semaphore(5,5);
    readonly TcpListener listener = new TcpListener(IPAddress.IPv6Any, 39861);
    TcpClient current;
    volatile bool paused;
    string pin;
    int tries;
    DateTime until;

    static string Hex(byte[] bytes) { return BitConverter.ToString(bytes).Replace("-",""); }
    static string Hash(byte[] bytes) { using(var h=SHA256.Create()) return Hex(h.ComputeHash(bytes)); }
    static X509Certificate2 Identity() {
        Directory.CreateDirectory(Dir);
        string path=Path.Combine(Dir,"identity");
        if (!File.Exists(path)) {
            using(var rsa=new RSACng(2048)) {
                var req=new CertificateRequest("CN=YaoJing",rsa,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1);
                using(var c=req.CreateSelfSigned(DateTimeOffset.UtcNow.AddDays(-1),DateTimeOffset.UtcNow.AddYears(5)))
                    File.WriteAllBytes(path,ProtectedData.Protect(c.Export(X509ContentType.Pfx),null,DataProtectionScope.CurrentUser));
            }
        }
        return new X509Certificate2(ProtectedData.Unprotect(File.ReadAllBytes(path),null,DataProtectionScope.CurrentUser));
    }
    T Add<T>(T c, string title,int y,int w,int h,int x=24) where T:Control {
        c.SetBounds(x,y,w,h); c.Text=title; Controls.Add(c); return c;
    }
    void ShowHost() { Show(); WindowState=FormWindowState.Normal; Activate(); }
    void Pair() {
        lock(gate) {
            if(paused || File.Exists(Device)) return;
            byte[] bytes=new byte[4];
            using(var rng=RandomNumberGenerator.Create()) rng.GetBytes(bytes);
            pin=(BitConverter.ToUInt32(bytes,0)%100000000).ToString("D8");
            tries=5; until=DateTime.UtcNow.AddMinutes(5);
            code.Text=Hash(cert.RawData).Substring(0,24)+pin;
        }
    }
    void RefreshState() {
        lock(gate) {
            bool connected=current!=null;
            state.Text=paused?"已暂停连接":connected?"●  手机正在控制主屏幕":File.Exists(Device)?"已绑定一台手机 · 等待连接":"未绑定 · 配对码 5 分钟内有效";
            tray.Text="遥境 · "+state.Text;
            tray.Icon=connected?SystemIcons.Warning:SystemIcons.Application;
            if(pin==null && !paused && !File.Exists(Device)) state.Text="未绑定 · 请生成配对码";
            if (DateTime.UtcNow>until || tries<=0 || paused || File.Exists(Device)) { pin=null; code.Clear(); }
        }
    }
    void Disconnect(bool revoke) {
        lock(gate) {
            if(current!=null) current.Close();
            pin=null;
            if(revoke) {File.Delete(Device);File.Delete(Target);destination=null;}
        }
        RefreshState();
    }
    Host() {
        cert=Identity();
        Text="遥境   /   Windows  0.4.1";
        Font=new Font("Microsoft YaHei UI",10);
        BackColor=Color.White; ForeColor=Color.FromArgb(16,58,73);
        ClientSize=new Size(510,518); FormBorderStyle=FormBorderStyle.FixedSingle;
        MaximizeBox=false; StartPosition=FormStartPosition.CenterScreen;
        Add(state,"",20,460,38).Font=new Font(Font.FontFamily,14,FontStyle.Bold);
        Add(new Label(),"电脑地址   ·   同一网络优先填写 IPv4",66,462,24);
        addresses.TabStop=false; addresses.Multiline=true; addresses.ReadOnly=true; addresses.ScrollBars=ScrollBars.Vertical;
        Add(addresses,"",94,460,82);
        Add(new Label(),"首次配对   ·   仅在自己的手机上输入完整代码",191,460,25);
        code.TabStop=false; code.ReadOnly=true; code.Font=new Font("Consolas",12);
        Add(code,"",220,460,32);
        Add(new Button(),"生成配对码",267,145,38).Click+=delegate { Pair(); };
        var pause=Add(new Button(),"暂停连接",267,145,38,181);
        pause.Click+=delegate { paused=!paused; pause.Text=paused?"恢复连接":"暂停连接"; Disconnect(false); };
        Add(new Button(),"解除绑定",267,145,38,339).Click+=delegate {
            if(MessageBox.Show("将断开当前连接并清除手机授权。","解除绑定",MessageBoxButtons.OKCancel)==DialogResult.OK) Disconnect(true);
        };
        var auto=Add(new CheckBox(),"登录 Windows 后自动启动并最小化到托盘",322,460,32);
        using(var run=Registry.CurrentUser.CreateSubKey(RunKey)) auto.Checked=run.GetValue("YaoJing")!=null;
        auto.CheckedChanged+=delegate {
            using(var run=Registry.CurrentUser.CreateSubKey(RunKey)) {
                if(auto.Checked) run.SetValue("YaoJing","\""+Application.ExecutablePath+"\" --tray");
                else run.DeleteValue("YaoJing",false);
            }
        };
        if(Environment.GetCommandLineArgs().Contains("--enable-startup")) auto.Checked=true;
        Add(new Label(),"关闭窗口后仍在托盘运行。右键托盘图标可退出。\n请保持电脑唤醒并解锁，勿向他人展示配对码。",368,464,58);
        Add(new Label(),"反向 IPv6 · 手机移动网络地址（清空并保存可关闭）",424,465,25);
        destination=File.Exists(Target)?File.ReadAllText(Target):null;
        var mobile=Add(new TextBox(),destination??"",457,367,34);
        Add(new Button(),"保存",451,84,40,401).Click+=delegate {
            string s=mobile.Text.Trim();
            IPAddress ip;
            if(s.Length==0){File.Delete(Target);destination=null;return;}
            if(!File.Exists(Device)|| !IPAddress.TryParse(s,out ip) || ip.AddressFamily!=AddressFamily.InterNetworkV6 ||
                (ip.GetAddressBytes()[0]&224)!=32){ MessageBox.Show("请先绑定手机，再填写手机的全球单播 IPv6。");return; }
            File.WriteAllText(Target,ip.ToString());destination=ip.ToString();
        };
        tray.ContextMenu=new ContextMenu();
        tray.ContextMenu.MenuItems.Add("打开遥境",delegate { ShowHost(); });
        tray.ContextMenu.MenuItems.Add("断开并暂停",delegate { if(!paused){ paused=true; pause.Text="恢复连接"; Disconnect(false); } });
        tray.ContextMenu.MenuItems.Add("退出",delegate { Application.Exit(); });
        tray.DoubleClick+=delegate { ShowHost(); };
        FormClosing+=delegate(object s,FormClosingEventArgs e) {
            if(e.CloseReason==CloseReason.UserClosing){ e.Cancel=true; lock(gate) pin=null; code.Clear(); Hide(); }
            else { paused=true; Disconnect(false); tray.Dispose(); }
        };
        var timer=new System.Windows.Forms.Timer { Interval=1000 };
        timer.Tick+=delegate { RefreshState(); };
        timer.Start();
        Action list=delegate {
            addresses.Lines=NetworkInterface.GetAllNetworkInterfaces().Where(n=>n.OperationalStatus==OperationalStatus.Up && !n.Description.ToLowerInvariant().Contains("vmware") &&
                (n.NetworkInterfaceType==NetworkInterfaceType.Wireless80211 || n.NetworkInterfaceType==NetworkInterfaceType.Ethernet))
                .OrderByDescending(n=>n.Name=="WLAN" || n.NetworkInterfaceType==NetworkInterfaceType.Wireless80211)
                .SelectMany(n=>n.GetIPProperties().UnicastAddresses.Where(a=>!a.Address.IsIPv6LinkLocal && !a.Address.ToString().StartsWith("169.254.")).OrderBy(a=>a.Address.AddressFamily).Select(a=>n.Name+"   "+a.Address)).ToArray();
        };
        list();
        NetworkChange.NetworkAddressChanged+=delegate { if(IsHandleCreated) BeginInvoke(list); };
        RefreshState(); tray.Visible=true;
        listener.Server.DualMode=true; listener.Server.ExclusiveAddressUse=true; listener.Start();
        new Thread(Accept){IsBackground=true}.Start();
        new Thread(Discover){IsBackground=true}.Start();
        new Thread(Reverse){IsBackground=true}.Start();
    }
    static byte[] Candidates(){
        var ips=NetworkInterface.GetAllNetworkInterfaces()
            .Where(n=>n.OperationalStatus==OperationalStatus.Up &&
                (n.NetworkInterfaceType==NetworkInterfaceType.Wireless80211 ||
                (n.NetworkInterfaceType==NetworkInterfaceType.Ethernet && n.GetIPProperties().GatewayAddresses.Count>0)))
            .OrderByDescending(n=>n.NetworkInterfaceType==NetworkInterfaceType.Wireless80211)
            .SelectMany(n=>n.GetIPProperties().UnicastAddresses.Select(a=>a.Address))
            .Where(ip=>ip.AddressFamily==AddressFamily.InterNetwork || (ip.GetAddressBytes()[0]&224)==32)
            .Distinct().Take(8);
        return Encoding.ASCII.GetBytes(string.Join(",",ips));
    }
    // A paired phone can request fresh addresses. No reusable credential on the LAN.
    void Discover(){
        try{
            using(var udp=new UdpClient(39861)){
                var peer=new IPEndPoint(IPAddress.Any,0);
                while(true){
                    try{
                        byte[] q=udp.Receive(ref peer);
                        if(paused || q.Length!=48 || !File.Exists(Device))continue;
                        using(var mac=new HMACSHA256(Encoding.ASCII.GetBytes(File.ReadAllText(Device)))){
                            byte[] expected=mac.ComputeHash(q,0,16);
                            int diff=0;
                            for(int i=0;i<32;i++)diff|=expected[i]^q[16+i];
                            if(diff!=0)continue;
                            byte[] data=q.Take(16).Concat(Candidates()).ToArray();
                            byte[] reply=data.Concat(mac.ComputeHash(data)).ToArray();
                            udp.Send(reply,reply.Length,peer);
                        }
                    }catch(Exception){Thread.Sleep(100);}
                }
            }
        }catch(SocketException){ /* Saved addresses still work if UDP is unavailable. */ }
    }
    void Reverse(){
        while(true){
            Thread.Sleep(5000);
            string target=destination;
            if(paused || target==null || !File.Exists(Device))continue;
            lock(gate) if(current!=null)continue;
            try{
                using(var c=new TcpClient(AddressFamily.InterNetworkV6)){
                    if(c.ConnectAsync(IPAddress.Parse(target),39862).Wait(3000) && target==destination)
                        Serve(c,true);
                }
            }catch(Exception ex){System.Diagnostics.Debug.WriteLine(ex);}
        }
    }
    void Accept() {
        while(true) {
            var c=listener.AcceptTcpClient();
            if(paused || !slots.WaitOne(0)){ c.Close(); continue; }
            ThreadPool.QueueUserWorkItem(delegate { try{ Serve(c); }catch(Exception ex){System.Diagnostics.Debug.WriteLine(ex);} finally{c.Close(); slots.Release();} });
        }
    }
    void Serve(TcpClient c,bool reverse=false) {
        c.NoDelay=true; c.ReceiveTimeout=10000; c.SendTimeout=6000;
        using(var tls=new SslStream(c.GetStream(),false)) {
            tls.AuthenticateAsServer(cert,false,SslProtocols.Tls12,false);
            var r=new BinaryReader(tls);
            int version=r.ReadByte();
            if(version!=1 && version!=2) return;
            string attempt=Encoding.ASCII.GetString(r.ReadBytes(8));
            byte[] secret=r.ReadBytes(32);
            if(secret.Length!=32) return;
            string digest=Hash(secret);
            lock(gate) {
                if(paused || current!=null) { tls.WriteByte(2); return; }
                if(File.Exists(Device)) {
                    if(File.ReadAllText(Device)!=digest) { tls.WriteByte(0); return; }
                } else {
                    if(pin==null || DateTime.UtcNow>until || tries--<=0 || attempt!=pin) { tls.WriteByte(0); return; }
                    File.WriteAllText(Device,digest); pin=null;
                }
                current=c;
            }
            try {
                tls.WriteByte(1);
                if(attempt=="AUTO----"){
                    byte[] data=Candidates();
                    var writer=new BinaryWriter(tls);
                    writer.Write(-61); writer.Write(data.Length); writer.Write(data); writer.Flush();
                }
                BeginInvoke((Action)delegate { Hide(); RefreshState(); tray.ShowBalloonTip(2500,"遥境","已授权的手机正在控制电脑",ToolTipIcon.Info); });
                Desktop.Run(c,tls,r,version==2 && File.Exists(Video.Tool),reverse);
            } finally { lock(gate) current=null; }
        }
    }
    [STAThread] static void Main(string[] args) {
        bool first;
        using(var mutex=new Mutex(true,@"Local\YaoJing.Office",out first)) {
            var open=new EventWaitHandle(false,EventResetMode.AutoReset,@"Local\YaoJing.Show"); if(!first){open.Set();return;}
            try {
                Desktop.SetProcessDPIAware();
                Application.EnableVisualStyles();
                var host=new Host();
                if(!args.Contains("--tray")) {host.Show(); host.Pair();}
                else {var handle=host.Handle;}
                ThreadPool.RegisterWaitForSingleObject(open,delegate {host.BeginInvoke((Action)host.ShowHost);},null,-1,false); Application.Run();
            } catch(Exception e){ MessageBox.Show(e.Message,"遥境启动失败"); }
        }
    }
}
