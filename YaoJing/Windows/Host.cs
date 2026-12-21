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

[assembly:System.Reflection.AssemblyVersion("0.6.1.0")]
class Host : Form {
    const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
    static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"YaoJing");
    static readonly string Device = Path.Combine(Dir,"phone");
    static readonly string Target = Path.Combine(Dir,"reverse-ipv6");
    volatile string destination;
    readonly X509Certificate2 cert;
    readonly PrivacyScreen privacy;
    readonly Button curtain=new Button(),choose=new Button(),reset=new Button();
    readonly CheckBox protectOnConnect=new CheckBox();
    [System.Runtime.InteropServices.DllImport("user32.dll")] static extern bool LockWorkStation();
    readonly NotifyIcon tray = new NotifyIcon();
    readonly Label state = new Label();
    readonly ListBox addresses=new ListBox();
    readonly TextBox code=new TextBox();
    readonly Button copyAddress=new Button(),copyCode=new Button();
    sealed class AddressRow{
        public string Ip,Adapter;
        public override string ToString(){return Ip+"   "+Adapter;}
    }
    void CopyText(string text,string label){
        if(String.IsNullOrWhiteSpace(text))return;
        try {
            var data=new DataObject();
            data.SetText(text,TextDataFormat.UnicodeText);
            data.SetData("ExcludeClipboardContentFromMonitorProcessing",new MemoryStream(new byte[4]));
            Clipboard.SetDataObject(data,true,4,40);
            state.Text=label+"已复制";
        } catch(System.Runtime.InteropServices.ExternalException){
            MessageBox.Show(this,"剪贴板正在使用，请稍后重试。");
        }
    }
    readonly object gate = new object();
    readonly Semaphore slots = new Semaphore(5,5);
    readonly TcpListener listener = new TcpListener(IPAddress.IPv6Any, 39861);
    // The first slot retains the original phone credential and reverse address.
    static readonly string[] Devices={Device,Path.Combine(Dir,"tablet")};
    static readonly string[] Labels={"手机","平板"};
    readonly TcpClient[] current=new TcpClient[Devices.Length];
    readonly Button pairButton=new Button(),scanButton=new Button();
    Form qrWindow;
    string qrPin;
    readonly TextBox mobile=new TextBox();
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
            if(paused || Devices.All(File.Exists) || current.Any(c=>c!=null)) return;
            byte[] bytes=new byte[4];
            using(var rng=RandomNumberGenerator.Create()) rng.GetBytes(bytes);
            pin=(BitConverter.ToUInt32(bytes,0)%100000000).ToString("D8");
            tries=5; until=DateTime.UtcNow.AddMinutes(5);
            code.Text=Hash(cert.RawData).Substring(0,24)+pin;
        }
    }
    static Bitmap RenderQr(string value) {
        using(var generator=new QRCoder.QRCodeGenerator())
        using(var data=generator.CreateQrCode(value,QRCoder.QRCodeGenerator.ECCLevel.M))
        using(var qr=new QRCoder.QRCode(data))
            return qr.GetGraphic(384/data.ModuleMatrix.Count);
    }
    void ShowQr(){
        if(qrWindow!=null){qrWindow.Activate();return;}
        string ips=string.Join(",",LocalAddresses().Where(ip=>ip.AddressFamily==AddressFamily.InterNetworkV6).Take(8));
        if(ips.Length==0){MessageBox.Show(this,"未找到可用的 IPv6 地址。请检查电脑网络，或手动输入 IPv4 连接。","遥境");return;}
        lock(gate){
            if(paused||Connected())return;
            Pair();
            RefreshState();
            qrPin=pin;
        }
        string text="YJ1|"+Hash(cert.RawData).Substring(0,24)+qrPin+"|"+ips;
        Bitmap image;
        try{image=RenderQr(text);}
        catch(Exception){lock(gate)pin=null;RefreshState();MessageBox.Show(this,"二维码生成失败，请使用手动配对。");return;}
        var form=new Form{Text="遥境   /   IPv6 扫码连接",BackColor=Color.White,ForeColor=ForeColor,
            Font=Font,ClientSize=new Size(424,476),StartPosition=FormStartPosition.Manual,
            FormBorderStyle=FormBorderStyle.FixedDialog,MaximizeBox=false,MinimizeBox=false};
        var title=new Label{Text=qrPin==null?"仅限已绑定设备 · IPv6 直连":"扫码配对 · 5 分钟内有效",TextAlign=ContentAlignment.MiddleCenter};
        title.SetBounds(0,6,424,40);form.Controls.Add(title);
        var box=new PictureBox{Image=image,SizeMode=PictureBoxSizeMode.CenterImage};
        box.SetBounds(20,46,384,384);form.Controls.Add(box);
        var note=new Label{Text="用自己的遥境扫码，请勿分享此码",TextAlign=ContentAlignment.MiddleCenter};
        note.SetBounds(0,430,424,40);form.Controls.Add(note);
        form.FormClosed+=delegate{
            image.Dispose();qrWindow=null;
            lock(gate){if(pin==qrPin){pin=null;code.Clear();}qrPin=null;}
        };
        form.Location=new Point(Left+(Width-form.Width)/2,Top+(Height-form.Height)/2);
        qrWindow=form;
        form.Show(this);
    }
    void RefreshState() {
        lock(gate) {
            bool connected=current.Any(c=>c!=null);
            bool full=Devices.All(File.Exists);
            scanButton.Enabled=!paused&&!connected;
            if(qrWindow!=null&&(!scanButton.Enabled||qrPin!=pin||
                    (qrPin!=null&&(DateTime.UtcNow>until||tries<=0||full))))qrWindow.Close();
            pairButton.Enabled=!paused && !full && !connected;
            pairButton.Text=full?"设备已满":Devices.Any(File.Exists)?"添加设备":"生成配对码";
            if(DateTime.UtcNow>until || tries<=0 || !pairButton.Enabled)pin=null;
            if(pin==null)code.Clear();
            string names=String.Join("、",Labels.Where((name,i)=>current[i]!=null));
            string paired=String.Join("、",Labels.Where((name,i)=>File.Exists(Devices[i])));
            state.Text=paused?"已暂停连接":connected?names+"正在控制电脑":
                pin!=null?"正在添加"+Labels[File.Exists(Device)?1:0]+" · 配对码 5 分钟有效":
                paired.Length==0?"未绑定 · 请生成配对码":paired+"已绑定 · 等待连接";
            tray.Text="遥境 · "+state.Text;
            tray.Icon=connected?SystemIcons.Warning:SystemIcons.Application;
        }
    }
    bool Connected(){
        lock(gate)return current.Any(c=>c!=null);
    }
    void UpdateCover(){
        bool active=privacy.Status==1;
        curtain.Enabled=Connected();
        curtain.Text=active?"关闭隐私屏":"开启隐私屏";
        choose.Enabled=!active;
        choose.Text=privacy.Custom?"更换壁纸":"选择壁纸";
        reset.Enabled=privacy.Custom&&!active;
        if(privacy.Status==2)state.Text="隐私屏未生效 · 请检查本机";
        else if(active)state.Text="隐私屏已开启 · 本机键鼠已暂停";
    }
    void SetCover(bool on){
        if(on && Connected() && !paused)privacy.Start();
        else privacy.Stop();
        UpdateCover();
    }
    int PrivacyCommand(TcpClient client,int slot,int action){
        if(action==1 || action==2){
            Invoke((Action)delegate{
                lock(gate)if(current[slot]!=client || paused)return;
                SetCover(action==1);
            });
        }
        return privacy.Status;
    }
    void ChangePicture(bool useDefault){
        try{
            if(useDefault)privacy.Choose(null);
            else using(var chooser=new OpenFileDialog{Title="选择隐私屏壁纸",Filter="图片|*.png;*.jpg;*.jpeg;*.bmp"}){
                if(chooser.ShowDialog(this)!=DialogResult.OK || privacy.Status==1)return;
                privacy.Choose(chooser.FileName);
            }
            UpdateCover();
        }catch(Exception){MessageBox.Show("无法读取壁纸，请使用较小的 JPG、PNG 或 BMP 文件。");}
    }
    void Disconnect() {
        privacy.Stop();
        lock(gate) {
            pin=null;
            foreach(var c in current)if(c!=null)c.Close();
        }
        RefreshState();
    }
    void Revoke(int i){
        if(MessageBox.Show("仅解除"+Labels[i]+"的授权并断开其连接。","解除绑定",
                MessageBoxButtons.OKCancel)!=DialogResult.OK)return;
        lock(gate){
            pin=null;
            File.Delete(Devices[i]);
            if(current[i]!=null)current[i].Close();
            if(i==0){destination=null;File.Delete(Target);mobile.Clear();}
        }
        RefreshState();
    }
    Host() {
        cert=Identity();
        privacy=new PrivacyScreen(Dir,delegate {
            BeginInvoke((Action)delegate{LockWorkStation();Disconnect();});
        });
        Application.ApplicationExit+=delegate{privacy.Dispose();};
        Text="遥境   /   Windows  0.6.1";
        Font=new Font("Microsoft YaHei UI",10);
        BackColor=Color.White; ForeColor=Color.FromArgb(16,58,73);
        ClientSize=new Size(510,638); FormBorderStyle=FormBorderStyle.FixedSingle;
        MaximizeBox=false; StartPosition=FormStartPosition.CenterScreen;
        Add(state,"",20,460,38).Font=new Font(Font.FontFamily,14,FontStyle.Bold);
        Add(new Label(),"电脑地址   ·   选中一行后复制",64,308,26);
        Add(copyAddress,"复制地址",54,145,36,339).Click+=delegate{
            var row=addresses.SelectedItem as AddressRow;
            if(row!=null)CopyText(row.Ip,"地址");
        };
        addresses.IntegralHeight=false;addresses.HorizontalScrollbar=true;
        addresses.Font=new Font("Consolas",10);
        addresses.SelectedIndexChanged+=delegate{copyAddress.Enabled=addresses.SelectedIndex>=0;};
        Add(addresses,"",94,460,82);
        Add(new Label(),"手动配对码   ·   仅供本人使用",191,302,25);
        Add(scanButton,"扫码连接",180,145,38,339).Click+=delegate{ShowQr();};
        code.TabStop=false; code.ReadOnly=true; code.Font=new Font("Consolas",11);
        Add(code,"",227,305,32);
        copyCode.Enabled=false;
        code.TextChanged+=delegate{copyCode.Enabled=code.Text.Length==32;};
        Add(copyCode,"复制配对码",222,145,38,339).Click+=delegate{
            RefreshState();if(copyCode.Enabled)CopyText(code.Text,"配对码");
        };
        Add(pairButton,"生成配对码",267,145,38).Click+=delegate { Pair(); RefreshState(); };
        var pause=Add(new Button(),"暂停连接",267,145,38,181);
        pause.Click+=delegate { paused=!paused; pause.Text=paused?"恢复连接":"暂停连接"; Disconnect(); };
        var revoke=Add(new Button(),"解除绑定",267,145,38,339);
        var menu=new ContextMenuStrip();
        revoke.Click+=delegate{
            menu.Items.Clear();
            for(int i=0;i<Devices.Length;i++){
                int index=i;
                menu.Items.Add("解除"+Labels[i]+"绑定",null,delegate{Revoke(index);}).Enabled=File.Exists(Devices[i]);
            }
            menu.Show(revoke,0,revoke.Height);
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
        Add(mobile,destination??"",457,274,34);
        Add(new Button(),"复制",451,83,40,307).Click+=delegate{CopyText(mobile.Text.Trim(),"手机地址");};
        Add(new Button(),"保存",451,84,40,401).Click+=delegate {
            string s=mobile.Text.Trim();
            IPAddress ip;
            if(s.Length==0){File.Delete(Target);destination=null;return;}
            if(!File.Exists(Device)|| !IPAddress.TryParse(s,out ip) || ip.AddressFamily!=AddressFamily.InterNetworkV6 ||
                (ip.GetAddressBytes()[0]&224)!=32){ MessageBox.Show("请先绑定手机，再填写手机的全球单播 IPv6。");return; }
            File.WriteAllText(Target,ip.ToString());destination=ip.ToString();
        };
        Add(protectOnConnect,"连接时自动开启隐私屏",510,460,30);
        using(var prefs=Registry.CurrentUser.OpenSubKey(@"Software\YaoJing"))
            protectOnConnect.Checked=prefs!=null && Convert.ToInt32(prefs.GetValue("Privacy",0))==1;
        protectOnConnect.CheckedChanged+=delegate{
            using(var prefs=Registry.CurrentUser.CreateSubKey(@"Software\YaoJing"))
                prefs.SetValue("Privacy",protectOnConnect.Checked?1:0);
        };
        Add(curtain,"开启隐私屏",546,145,38).Click+=delegate{SetCover(privacy.Status!=1);};
        Add(choose,"选择壁纸",546,145,38,181).Click+=delegate{ChangePicture(false);};
        Add(reset,"恢复默认",546,145,38,339).Click+=delegate{ChangePicture(true);};
        Add(new Label(),"本机按 Ctrl + Alt + F12 可紧急断开并锁定 Windows",597,465,27);
        SystemEvents.DisplaySettingsChanged+=delegate{
            if(IsHandleCreated)BeginInvoke((Action)delegate{
                if(privacy.Status==1){privacy.Stop();SetCover(true);}
            });
        };
        tray.ContextMenu=new ContextMenu();
        tray.ContextMenu.MenuItems.Add("打开遥境",delegate { ShowHost(); });
        tray.ContextMenu.MenuItems.Add("断开并暂停",delegate { if(!paused){ paused=true; pause.Text="恢复连接"; Disconnect(); } });
        tray.ContextMenu.MenuItems.Add("退出",delegate { Application.Exit(); });
        tray.DoubleClick+=delegate { ShowHost(); };
        FormClosing+=delegate(object s,FormClosingEventArgs e) {
            if(e.CloseReason==CloseReason.UserClosing){ e.Cancel=true; lock(gate) pin=null; if(qrWindow!=null)qrWindow.Close();code.Clear(); Hide(); }
            else { paused=true; Disconnect(); tray.Dispose(); }
        };
        var timer=new System.Windows.Forms.Timer { Interval=1000 };
        timer.Tick+=delegate { RefreshState(); UpdateCover(); };
        timer.Start();
        Action list=delegate {
            var previous=addresses.SelectedItem as AddressRow;
            var rows=NetworkInterface.GetAllNetworkInterfaces().Where(n=>n.OperationalStatus==OperationalStatus.Up && !n.Description.ToLowerInvariant().Contains("vmware") &&
                (n.NetworkInterfaceType==NetworkInterfaceType.Wireless80211 || n.NetworkInterfaceType==NetworkInterfaceType.Ethernet))
                .OrderByDescending(n=>n.Name=="WLAN" || n.NetworkInterfaceType==NetworkInterfaceType.Wireless80211)
                .SelectMany(n=>n.GetIPProperties().UnicastAddresses.Where(a=>!a.Address.IsIPv6LinkLocal && !a.Address.ToString().StartsWith("169.254."))
                    .OrderByDescending(a=>a.Address.AddressFamily==AddressFamily.InterNetworkV6 && (a.Address.GetAddressBytes()[0]&224)==32)
                    .Select(a=>new AddressRow{Ip=a.Address.ToString(),Adapter=n.Name})).ToArray();
            addresses.Items.Clear();addresses.Items.AddRange(rows);
            addresses.SelectedItem=rows.FirstOrDefault(r=>previous!=null&&r.Ip==previous.Ip)??rows.FirstOrDefault();
            copyAddress.Enabled=addresses.SelectedIndex>=0;
        };
        list();
        NetworkChange.NetworkAddressChanged+=delegate { if(IsHandleCreated) BeginInvoke((Action)delegate{
            list();if(qrWindow!=null)qrWindow.Close();
        }); };
        RefreshState(); UpdateCover(); tray.Visible=true;
        listener.Server.DualMode=true; listener.Server.ExclusiveAddressUse=true; listener.Start();
        new Thread(Accept){IsBackground=true}.Start();
        new Thread(Discover){IsBackground=true}.Start();
        new Thread(Reverse){IsBackground=true}.Start();
    }
    static System.Collections.Generic.IEnumerable<IPAddress> LocalAddresses(){
        return NetworkInterface.GetAllNetworkInterfaces()
            .Where(n=>n.OperationalStatus==OperationalStatus.Up &&
                (n.NetworkInterfaceType==NetworkInterfaceType.Wireless80211 ||
                (n.NetworkInterfaceType==NetworkInterfaceType.Ethernet && n.GetIPProperties().GatewayAddresses.Count>0)))
            .OrderByDescending(n=>n.NetworkInterfaceType==NetworkInterfaceType.Wireless80211)
            .SelectMany(n=>n.GetIPProperties().UnicastAddresses.Select(a=>a.Address))
            .Where(ip=>ip.AddressFamily==AddressFamily.InterNetwork || (ip.GetAddressBytes()[0]&224)==32)
            .Distinct();
    }
    static byte[] Candidates(){
        return Encoding.ASCII.GetBytes(string.Join(",",LocalAddresses().Take(8)));
    }
    // A paired phone can request fresh addresses. No reusable credential on the LAN.
    void Discover(){
        try{
            using(var udp=new UdpClient(39861)){
                var peer=new IPEndPoint(IPAddress.Any,0);
                while(true){
                    try{
                        byte[] q=udp.Receive(ref peer);
                        if(paused || q.Length!=48)continue;
                        foreach(string path in Devices){
                            if(!File.Exists(path))continue;
                            using(var mac=new HMACSHA256(Encoding.ASCII.GetBytes(File.ReadAllText(path)))){
                                byte[] expected=mac.ComputeHash(q,0,16);
                                int diff=0;
                                for(int i=0;i<32;i++)diff|=expected[i]^q[16+i];
                                if(diff!=0)continue;
                                byte[] data=q.Take(16).Concat(Candidates()).ToArray();
                                byte[] reply=data.Concat(mac.ComputeHash(data)).ToArray();
                                udp.Send(reply,reply.Length,peer);
                                break;
                            }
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
            lock(gate) if(current[0]!=null)continue;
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
            int slot;bool firstConnection;
            lock(gate) {
                if(paused){tls.WriteByte(2);return;}
                slot=Array.FindIndex(Devices,path=>File.Exists(path) && File.ReadAllText(path)==digest);
                if(slot<0){
                    slot=Array.FindIndex(Devices,path=>!File.Exists(path));
                    if(reverse || slot<0 || attempt=="AUTO----" || pin==null ||
                        DateTime.UtcNow>until || tries--<=0 || attempt!=pin){tls.WriteByte(0);return;}
                    File.WriteAllText(Devices[slot],digest);
                }
                if(reverse && slot!=0){tls.WriteByte(0);return;}
                if(current[slot]!=null){tls.WriteByte(2);return;}
                pin=null;
                firstConnection=!current.Any(item=>item!=null);
                current[slot]=c;
            }
            try {
                tls.WriteByte(1);
                if(attempt=="AUTO----"){
                    byte[] data=Candidates();
                    var writer=new BinaryWriter(tls);
                    writer.Write(-61); writer.Write(data.Length); writer.Write(data); writer.Flush();
                }
                Invoke((Action)delegate {
                    Hide();RefreshState();
                    if(firstConnection && protectOnConnect.Checked)SetCover(true);
                    UpdateCover();
                    if(privacy.Status!=1)tray.ShowBalloonTip(2500,"遥境","已授权的"+Labels[slot]+"正在控制电脑",ToolTipIcon.Info);
                });
                Desktop.Run(c,tls,r,version==2 && File.Exists(Video.Tool),reverse,action=>PrivacyCommand(c,slot,action));
            } finally {
                lock(gate)current[slot]=null;
                if(IsHandleCreated)BeginInvoke((Action)delegate{
                    if(!Connected())privacy.Stop();
                    RefreshState();UpdateCover();
                });
            }
        }
    }
    [STAThread] static void Main(string[] args) {
        AppDomain.CurrentDomain.AssemblyResolve+=delegate(object sender,ResolveEventArgs e){
            if(new System.Reflection.AssemblyName(e.Name).Name!="QRCoder")return null;
            using(var stream=typeof(Host).Assembly.GetManifestResourceStream("QRCoder.dll"))
            using(var data=new MemoryStream()){
                stream.CopyTo(data);return System.Reflection.Assembly.Load(data.ToArray());
            }
        };
        bool first;
        using(var mutex=new Mutex(true,@"Local\YaoJing.Office",out first)) {
            var open=new EventWaitHandle(false,EventResetMode.AutoReset,@"Local\YaoJing.Show"); if(!first){open.Set();return;}
            try {
                Desktop.SetProcessDPIAware();
                Application.EnableVisualStyles();
                var host=new Host();
                if(!args.Contains("--tray")) {host.Show(); if(!Devices.Any(File.Exists))host.Pair();}
                else {var handle=host.Handle;}
                ThreadPool.RegisterWaitForSingleObject(open,delegate {host.BeginInvoke((Action)host.ShowHost);},null,-1,false); Application.Run();
            } catch(Exception e){ MessageBox.Show(e.Message,"遥境启动失败"); }
        }
    }
}
