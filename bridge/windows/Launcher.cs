using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Reflection;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

[assembly: AssemblyTitle("Freecode Bridge")]
[assembly: AssemblyProduct("Freecode Remote")]
[assembly: AssemblyVersion("1.5.0.0")]

sealed partial class Launcher : Form {
    readonly Color ink = Color.FromArgb(21,21,21), panel = Color.FromArgb(36,36,36);
    readonly Color accent = Color.FromArgb(238,238,238), dim = Color.FromArgb(171,171,171);
    readonly string home, runtime;
    readonly NotifyIcon tray=new NotifyIcon();
    readonly Key pair;
    readonly EventWaitHandle restore=new EventWaitHandle(false,EventResetMode.AutoReset,@"Local\FreecodeBridgeRestore");
    RegisteredWaitHandle watcher;
    void Reveal(){
        if(closing||IsDisposed)return;
        Show(); WindowState=FormWindowState.Normal;Activate();
        tray.Visible=false;
    }
    void ToTray(){
        tray.Visible=true;
        Hide();
    }
    void SwitchAddress(string ip){
        if(busy||ip==hosts.Text)return;
        if(server==null){hosts.SelectedItem=ip;Hint();return;}
        Stop(false,ip);
    }
    readonly ComboBox hosts = new ComboBox();

    readonly PictureBox code = new PictureBox();
    readonly System.Windows.Forms.Timer timer = new System.Windows.Forms.Timer { Interval=2500 };
    readonly Key power, copy, refresh;
    readonly Label status, note, stats, prompt;
    readonly bool test;
    Process server;
    bool busy, closing;
    string token, error;
    string EnvPath { get { return Path.Combine(home, ".env"); } }

    [STAThread] static int Main(string[] args) {
        bool test = args.Length==1 && args[0]=="--self-test";
        bool owner;
        using (var gate = new Mutex(true, test ? null : @"Local\FreecodeRemoteBridge", out owner)) {
            if (!owner) {
                EventWaitHandle signal;
                if(EventWaitHandle.TryOpenExisting(@"Local\FreecodeBridgeRestore",out signal)){
                    using(signal)signal.Set();return 0;
                }
                MessageBox.Show("An older bridge window is open. Close it before launching the update.");return 1;
            }
            if(test)Application.SetUnhandledExceptionMode(UnhandledExceptionMode.ThrowException);
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            try {
                using (var app=new Launcher(test)){
                    try { Application.Run(app); }
                    finally { app.Cleanup(); }
                }
                return Environment.ExitCode;
            } catch (Exception e) {
                if (!test) MessageBox.Show(e.Message,"Freecode Bridge");
                return 1;
            }
        }
    }

    Launcher(bool selfTest) {
        test=selfTest;
        if(test){Opacity=0;ShowInTaskbar=false;Environment.ExitCode=1;}
        home=test?Path.Combine(Path.GetTempPath(),"Freecode-test-"+Guid.NewGuid().ToString("N")):
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Freecode Remote");
        runtime=Path.Combine(home,"runtime-"+Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(home);
        Text="Freecode Bridge"; Icon=Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        FormBorderStyle=FormBorderStyle.FixedSingle; MaximizeBox=false; StartPosition=FormStartPosition.CenterScreen;
        BackColor=ink; ForeColor=Color.White; Font=new Font("Segoe UI",10);
        AutoScaleMode=AutoScaleMode.None;ClientSize=new Size(920,600);DoubleBuffered=true;
        TextAt("Freecode Remote",80,16,300,26,20,pale,true);
        TextAt("Bridge for Windows",80,42,300,20,13,dim);
        tray.Icon=Icon;tray.Text="Freecode Bridge";
        tray.DoubleClick+=(s,e)=>Reveal();
        var menu=new ContextMenuStrip();
        menu.Items.Add("Show bridge",null,(s,e)=>Reveal());
        menu.Items.Add("Exit bridge",null,(s,e)=>{Reveal();Close();});
        tray.ContextMenuStrip=menu;
        ActionAt("Data folder","folder",640,17,144,()=>Process.Start("explorer.exe","\""+home+"\"")).Back=ink;
        ActionAt("Hide","hide",796,17,96,ToTray).Back=ink;
        status=TextAt("Preparing bridge…",48,98,488,46,30,pale,true);
        stats=TextAt("",52,148,480,28,16,Color.FromArgb(34,197,94),true);
        uptime=TextAt("",52,184,480,26,14,dim);
        count=TextAt("",52,212,490,26,14,dim);
        TextAt("Connection",52,288,240,30,18,pale,true);
        TextAt("IP address",52,324,260,24,13,dim,true);
        TextAt("Port",340,324,112,24,13,dim,true);
        address.SetBounds(51,352,272,46);address.Glyph="address";
        address.Font=new Font("Consolas",17,FontStyle.Regular,GraphicsUnit.Pixel);
        address.AccessibleName="IP address";address.Click+=(s,e)=>ShowAddresses();Controls.Add(address);
        port.Font=address.Font;port.BackColor=panel;port.ForeColor=pale;port.BorderStyle=BorderStyle.None;
        port.MaxLength=5;port.Text="8787";port.SetBounds(355,366,92,25);port.AccessibleName="Port";Controls.Add(port);
        string cfg=File.Exists(EnvPath)?File.ReadAllText(EnvPath):"";
        int saved;
        if(int.TryParse(Read(cfg,"PORT"),out saved)&&saved>0&&saved<=65535)port.Text=saved.ToString();
        LoadAddresses(Read(cfg,"HOST"));
        refresh=ActionAt("","refresh",475,352,58,RefreshIPs);
        refresh.AccessibleName="Refresh IPs";tips.SetToolTip(refresh,"Refresh IPs");
        note=TextAt("",52,408,480,60,14,dim);
        power=ActionAt("Start bridge","power",51,500,482,()=>{if(server==null) Start(); else Stop(false);});
        TextAt("Pair your phone",588,100,288,30,18,pale,true).TextAlign=ContentAlignment.MiddleCenter;
        code.SetBounds(612,142,240,240);code.Visible=false;code.SizeMode=PictureBoxSizeMode.CenterImage;
        Controls.Add(code);
        prompt=TextAt("",588,268,288,70,14,dim);prompt.TextAlign=ContentAlignment.MiddleCenter;
        TextAt("1.  Turn on Tailscale on your phone\n2.  Open Freecode Remote\n3.  Tap Scan QR code",612,428,260,68,13,dim);
        copy=ActionAt("Copy token","copy",612,510,240,()=>{
            try {Clipboard.SetText(token);copy.Text="Copied";}
            catch {copy.Text="Try again";}
        });
        pair=ActionAt("Use Tailscale","link",612,350,240,()=>{
            RefreshIPs();
            if(hosts.Items.Count>1)SwitchAddress(hosts.Items[1].ToString());
        });pair.Primary=true;
        hosts.SelectedIndexChanged+=(s,e)=>Hint();
        timer.Tick+=async (s,e)=>await Check();
        FormClosing+=(s,e)=>{
            if(closing)return;
            if(busy){e.Cancel=true;return;}
            if(server!=null){e.Cancel=true;Stop(true);}
        };
        Lock(true);
        Shown+=async (s,e)=>{
            if(!test)watcher=ThreadPool.RegisterWaitForSingleObject(restore,(o,timeout)=>{
                try{BeginInvoke((Action)Reveal);}catch(InvalidOperationException){}
            },null,Timeout.Infinite,false);
            try {
                if(!File.Exists(Path.Combine(home,"projects.json")))File.WriteAllText(Path.Combine(home,"projects.json"),"[]");
                await Task.Run((Action)Extract);
                if(test){
                    var probe=new System.Net.Sockets.TcpListener(IPAddress.Loopback,0);
                    probe.Start(); port.Text=((IPEndPoint)probe.LocalEndpoint).Port.ToString();probe.Stop();
                }
                Start();
            }catch(Exception ex){Fail(ex.Message);}
        };
    }
    void Cleanup(){
        if(watcher!=null)watcher.Unregister(null);
        restore.Dispose();tray.Visible=false;tray.Dispose();timer.Dispose();
        if(server!=null){
            EndProcess(server);
            server.Dispose();
        }
        string folder=test?home:runtime;
        for(int attempt=0;attempt<12;attempt++){
            try {
                if(Directory.Exists(folder))Directory.Delete(folder,true);
                return;
            } catch(IOException){} catch(UnauthorizedAccessException){}
            Thread.Sleep(100+attempt*45);
        }
        if(test)Environment.ExitCode=2;
    }
    static void EndProcess(Process p){
        try{
            try{p.StandardInput.WriteLine("stop");p.StandardInput.Close();}catch(IOException){}
            if(!p.WaitForExit(8000)){p.Kill();p.WaitForExit(3000);}
        }catch(InvalidOperationException){}catch(System.ComponentModel.Win32Exception){}
    }
    void Extract(){
        using(var data=Assembly.GetExecutingAssembly().GetManifestResourceStream("runtime"))
        using(var zip=new ZipArchive(data,ZipArchiveMode.Read))zip.ExtractToDirectory(runtime);
    }
    static string Read(string cfg,string name){
        return Regex.Match(cfg,@"(?m)^\s*"+name+@"[ \t]*=[ \t]*([^\r\n]*)").Groups[1].Value.Trim().Trim('"','\'');
    }
    void RefreshIPs(){
        var current=hosts.Text;
        LoadAddresses(current);
        if(server!=null && current!=hosts.Text){
            hosts.Items.Add(current);hosts.SelectedItem=current;
        }
        Hint();
    }
    void LoadAddresses(string saved){
        hosts.Items.Clear();hosts.Items.Add("127.0.0.1");
        foreach(var adapter in NetworkInterface.GetAllNetworkInterfaces()){
            if(adapter.OperationalStatus!=OperationalStatus.Up ||
              (adapter.Name+" "+adapter.Description).IndexOf("Tailscale",StringComparison.OrdinalIgnoreCase)<0)continue;
            foreach(var a in adapter.GetIPProperties().UnicastAddresses){
                byte[] b=a.Address.GetAddressBytes();
                if(b.Length==4 && b[0]==100 && b[1]>=64 && b[1]<=127 && !hosts.Items.Contains(a.Address.ToString()))
                    hosts.Items.Add(a.Address.ToString());
            }
        }
        hosts.SelectedIndex=Math.Max(0,hosts.Items.IndexOf(saved));
    }
    void Hint(){
        address.Text=hosts.Text;
        bool local=hosts.SelectedIndex==0;
        bool live=server!=null&&!busy;
        code.Visible=live&&!local;
        pair.Visible=local&&!busy;pair.Enabled=!busy;
        pair.Text=hosts.Items.Count>1?"Use Tailscale":"Find Tailscale";
        prompt.SetBounds(588,live&&!local?390:268,288,live&&!local?26:70);
        prompt.Text=live&&!local?"Scan with Freecode Remote":busy?"Please wait…":local?
            (hosts.Items.Count>1?"Tailscale detected\n"+hosts.Items[1]:"Connect Tailscale on this PC,\nthen try again."):"Start the bridge for a pairing code.";
        note.Text=live ? (local?"Only this PC can connect. Use Tailscale to pair your phone.":"Anyone with the pairing code and network access can control this PC.") :
            (local?"Choose a Tailscale address for phone access.":"Check the address matches your PC’s Tailscale IP.");
        if(!busy&&live)status.Text=local?"This PC only":"Ready for your phone";
        tray.Text=live?"Freecode Bridge • "+hosts.Text+":"+port.Text:"Freecode Bridge • "+status.Text;
        Invalidate();
    }
    void Lock(bool value){
        busy=value;
        power.Enabled=!busy;
        address.Enabled=refresh.Enabled=!busy;
        port.ReadOnly=busy||server!=null;
        port.ForeColor=port.ReadOnly?dim:pale;
        tips.SetToolTip(port,port.ReadOnly?"Stop the bridge to change the port":"TCP port");
        copy.Enabled=!busy && server!=null;
        power.Primary=server==null;
        power.Text=server==null?"Start bridge":"Stop bridge";
        Hint();
    }
    void Fail(string why){
        status.Text="Offline";status.ForeColor=Color.Salmon;Lock(false);note.Text=why;
        if(test){Environment.ExitCode=1;closing=true;Close();}
    }
    void Clear(){
        timer.Stop();stats.Text=count.Text=uptime.Text="";copy.Text="Copy token";token=null;
        var old=code.Image;code.Image=null;if(old!=null)old.Dispose();
        code.BackColor=panel;code.Visible=false;
    }
    async void Start(){
        Lock(true);Clear();status.Text="Starting…";status.ForeColor=dim;
        Process p=null;error="";
        try{
            string cfg=File.Exists(EnvPath)?File.ReadAllText(EnvPath):"";
            int number;
            if(!int.TryParse(port.Text,out number)||number<1||number>65535)throw new Exception("Enter a port between 1 and 65535.");
            port.Text=number.ToString();
            token=Read(cfg,"BRIDGE_TOKEN");
            if(token.Length==0){
                byte[] bytes=new byte[32];
                using(var random=System.Security.Cryptography.RandomNumberGenerator.Create())random.GetBytes(bytes);
                token=Convert.ToBase64String(bytes).TrimEnd('=').Replace('+','-').Replace('/','_');
            }
            if(!Regex.IsMatch(token,@"^[a-zA-Z0-9_.-]{32,256}$"))throw new Exception("Check BRIDGE_TOKEN in the data folder.");
            File.WriteAllText(EnvPath,"HOST="+hosts.Text+"\r\nPORT="+port.Text+"\r\nBRIDGE_TOKEN="+token+"\r\n");
            var info=new ProcessStartInfo(Path.Combine(runtime,"node.exe"),"\""+Path.Combine(runtime,"dist","server.js")+"\" --desktop"){
                WorkingDirectory=home,UseShellExecute=false,CreateNoWindow=true,
                RedirectStandardInput=true,RedirectStandardOutput=true,RedirectStandardError=true
            };
            info.EnvironmentVariables.Remove("NODE_OPTIONS");
            info.EnvironmentVariables.Remove("NODE_PATH");
            info.EnvironmentVariables["PATH"]=runtime+";"+Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),"npm")+";"+info.EnvironmentVariables["PATH"];
            p=Process.Start(info);server=p;
            p.ErrorDataReceived+=(s,e)=>{if(e.Data!=null && e.Data.Contains("EADDRINUSE"))error="Port already in use. Select another port.";};
            p.BeginErrorReadLine();
            var read=p.StandardOutput.ReadLineAsync();
            if(await Task.WhenAny(read,Task.Delay(20000))!=read)throw new Exception("Startup timed out.");
            string line=await read;
            if(line==null || !line.StartsWith("READY "))throw new Exception(error.Length>0?error:"Could not start. Check the selected address and port.");
            DrawCode(line.Substring(6));
            Lock(false);status.ForeColor=pale;
            stats.Text="●  "+(hosts.SelectedIndex==0?"Listening on ":"Listening on Tailscale  ")+hosts.Text+":"+port.Text;
            timer.Start();await Check();
        }catch(Exception ex){
            if(p!=null){try{if(!p.HasExited)p.Kill();}catch{}p.Dispose();}
            server=null;Clear();Fail(ex.Message);
        }
    }
    void DrawCode(string matrix){
        var rows=matrix.Split('/');int scale=code.Width/(rows.Length+8);
        var bmp=new Bitmap(code.Width,code.Height);
        int offset=(code.Width-rows.Length*scale)/2;
        using(var g=Graphics.FromImage(bmp)){
            g.Clear(Color.White);
            for(int y=0;y<rows.Length;y++)for(int x=0;x<rows.Length;x++)
                if(rows[y][x]=='1')g.FillRectangle(Brushes.Black,offset+x*scale,offset+y*scale,scale,scale);
        }
        code.Image=bmp;
    }
    async Task Check(){
        var p=server;if(p==null||busy)return;
        if(p.HasExited){server=null;p.Dispose();Clear();Fail("Bridge process exited. Start it again.");return;}
        string url="http://"+hosts.Text+":"+port.Text+"/api/";
        timer.Stop();
        try{
            using(var client=new WebClient()){
                client.Proxy=null;client.Headers["Authorization"]="Bearer "+token;
                string result=await client.DownloadStringTaskAsync(url+"health");
                if(test){
                    for(int retry=0;retry<40 && result.Contains("\"Checking\"");retry++){
                        await Task.Delay(300);
                        result=await client.DownloadStringTaskAsync(url+"health");
                    }
                    if(Environment.GetEnvironmentVariable("VERIFY_FREECODE")=="1" && !result.Contains("freecode 0."))throw new Exception("CLI not ready");
                }
                if(server!=p||busy)return;
                string count=Regex.Match(result,"\"activeSessions\":([0-9]+)").Groups[1].Value;
                this.count.Text=count+(count=="1"?" active session":" active sessions")+"   ·   "+(result.Contains("\"Unavailable\"")?"freecode unavailable — check installation":result.Contains("\"Checking\"")?"Checking freecode…":"freecode available");
                int seconds;
                if(int.TryParse(Regex.Match(result,"\"uptime\":([0-9]+)").Groups[1].Value,out seconds))
                    uptime.Text="Uptime   "+(seconds/3600).ToString("00")+":"+((seconds/60)%60).ToString("00")+":"+(seconds%60).ToString("00");
#if PREVIEW
                if(test){
                    using(var image=new Bitmap(Width,Height)){DrawToBitmap(image,new Rectangle(0,0,Width,Height));image.Save("preview.png");}
                    pair.Visible=false;code.Visible=true;prompt.SetBounds(588,390,288,26);prompt.Text="Scan with Freecode Remote";
                    using(var image=new Bitmap(Width,Height)){DrawToBitmap(image,new Rectangle(0,0,Width,Height));image.Save("qr.png");}
                }
#endif
                if(test){
                    ToTray();
                    if(Visible||!tray.Visible)throw new Exception("Tray hide failed");
                    Reveal();
                    if(!Visible||tray.Visible)throw new Exception("Tray restore failed");
                    client.Headers["Content-Type"]="application/json";
                    string session=await client.UploadStringTaskAsync(url+"sessions","POST","{\"autoStartFreecode\":false,\"cwd\":\""+Path.GetTempPath().Replace("\\","\\\\")+"\"}");
                    string id=Regex.Match(session,"\"id\":\"([a-f0-9-]+)\"").Groups[1].Value;
                    if(count!="0"||id.Length!=36||code.Image==null)throw new Exception();
                    await client.UploadStringTaskAsync(url+"sessions/"+id,"DELETE","");
                    for(int i=0;i<50;i++){
                        await Task.Delay(150);
                        if((await client.DownloadStringTaskAsync(url+"sessions")).Trim()=="[]")break;
                        if(i==49)throw new TimeoutException("PTY did not exit");
                    }
                    Environment.ExitCode=0;Stop(true);
                }
            }
        }catch{
            if(test){Environment.ExitCode=1;Stop(true);}
            else if(server==p&&!busy)count.Text="Health check unavailable";
        }finally{if(server==p&&!busy)timer.Start();}
    }
    async void Stop(bool exit,string next=null){
        if(!test && MessageBox.Show(this,next==null?"Stopping the bridge ends all running sessions. Continue?":"Switch to "+next+"? The bridge will restart and end any running sessions.",next==null?"Stop bridge":"Switch address",MessageBoxButtons.YesNo,MessageBoxIcon.Warning,MessageBoxDefaultButton.Button2)!=DialogResult.Yes)return;
        Lock(true);Clear();status.Text="Stopping…";status.ForeColor=dim;
        var p=server;
        await Task.Run(()=>EndProcess(p));
        p.Dispose();server=null;status.Text="Bridge stopped";Lock(false);
        if(exit){closing=true;Close();}else if(next!=null){hosts.SelectedItem=next;Start();}
    }
}
