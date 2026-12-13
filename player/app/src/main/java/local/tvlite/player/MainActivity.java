package local.tvlite.player;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;
import jcifs.CIFSContext;
import jcifs.config.PropertyConfiguration;
import jcifs.context.BaseContext;
import jcifs.smb.NtlmPasswordAuthenticator;
import jcifs.smb.SmbFile;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private CIFSContext smb;
    private String root="",folder="",user="",password="",domain="",video="";
    private boolean guestMode=true;
    private ArrayList<Entry> entries=new ArrayList<>();
    private LibVLC vlc; private MediaPlayer player; private FrameLayout controls;
    private TextView status, time, remaining, playbackState; private View playToggle; private Timeline timeline; private boolean playbackStarted=false,buffering=true,ended=false,trackMenu=false; private long pendingSeek=-1;  private boolean playingScreen=false; private int generation=0;
    private final Set<String> subtitlesAdded=new HashSet<>();
    private final Runnable hideLater=()->{if(playingScreen&&player!=null&&player.isPlaying()&&!buffering&&!trackMenu&&pendingSeek<0)hideControls();};
    private final Runnable commitSeek=()->{long target=pendingSeek;pendingSeek=-1;if(player!=null&&playingScreen&&target>=0&&player.isSeekable())player.setTime(target);refreshPlayback();scheduleHide();};
    private final Runnable tick=new Runnable(){public void run(){if(player!=null&&playingScreen){if(controls!=null&&controls.getVisibility()==View.VISIBLE)refreshPlayback();ui.postDelayed(this,500);}}};
    private static class Entry { String name,url; boolean dir; Entry(String n,String u,boolean d){name=n;url=u;dir=d;} }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void immersive(){getWindow().getDecorView().setSystemUiVisibility(5894);}
    @Override public void onCreate(Bundle b){super.onCreate(b);immersive();store=new ServerStore(this);showHome(true);}
    private GradientDrawable bg(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(14));return d;}
    private TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextColor(Color.WHITE);t.setTextSize(size);return t;}
    private LinearLayout page(String title){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(42),dp(24),dp(42),dp(22));l.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff354b67,0xff121b2a,0xff0d131d}));TextView h=text(title,28);h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);l.addView(h);setContentView(l);return l;}
    private Button button(String title,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(16);b.setTextColor(Color.WHITE);b.setBackground(bg(0xff283548));b.setFocusable(true);b.setOnFocusChangeListener((v,f)->{v.setBackground(bg(f?0xff477ab5:0xff283548));v.animate().scaleX(f?1.035f:1f).scaleY(f?1.035f:1f).setDuration(120).start();});b.setOnClickListener(v->action.run());return b;}
    private void row(LinearLayout l,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.setMargins(0,dp(5),0,dp(5));l.addView(v,p);}
    private EditText field(LinearLayout l,String hint,String value,boolean secret){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setText(value);e.setTextColor(Color.WHITE);e.setHintTextColor(0xffa8b5c9);e.setTextSize(17);if(secret)e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);row(l,e);return e;}
    private ServerStore store;
    private boolean homePage=false,editing=false;
    private String serverHost="",connectionState="";
    private String resumeFolder="";
    private String activeLogin="";
    private TextView connectionLabel;
        private final ArrayList<String> shareNames=new ArrayList<>();
    private boolean sharePage=false;
    private void applyProfile(ServerStore.Profile p){
        closeSmb();serverHost=p.host;guestMode=p.guest;activeLogin=p.login;domain="";user=p.guest?"guest":p.login;password=store.password(p);
        if(!guestMode&&user.contains("\\")){String[] split=user.split("\\\\",2);domain=split[0];user=split[1];}
        shareNames.clear();shareNames.addAll(p.shares);root="";folder="";resumeFolder=p.lastFolder;connectionState="正在连接…";
    }
    private void showHome(boolean restore){
        generation++;cancelDiscovery();playingScreen=false;homePage=true;sharePage=false;root="";folder="";
        if(restore){
            ServerStore.Profile p=store.last();
            if(p==null){String h=getPreferences(0).getString("host","");if(validHost(h)&&getPreferences(0).getBoolean("guest",true)){p=new ServerStore.Profile(h,true,"");}}
            if(p!=null){applyProfile(p);renderHome();refreshHome();return;}
        }
        renderHome();
    }
    private void renderHome(){
        homePage=true;sharePage=false;playingScreen=false;
        LinearLayout base=page("Player");
        LinearLayout body=new LinearLayout(this);body.setOrientation(0);base.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(1);nav.setPadding(0,dp(14),dp(20),0);body.addView(nav,new LinearLayout.LayoutParams(dp(180),-1));
        row(nav,button("首页",()->{if(homePage)return;showHome(false);}));
        row(nav,button("网络共享",()->showServerList()));
        row(nav,button("添加服务器",()->{editing=false;showConnect();}));
        row(nav,button("服务器设置",()->showServerSettings()));
        LinearLayout main=new LinearLayout(this);main.setOrientation(1);main.setPadding(dp(12),dp(14),dp(5),0);body.addView(main,new LinearLayout.LayoutParams(0,-1,1));
        connectionLabel=text(serverHost.isEmpty()?"私人影音 · 网络共享":serverHost+"  ·  "+connectionState,15);connectionLabel.setTextColor(0xffb9c9dd);main.addView(connectionLabel);
        ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);scroll.setPadding(dp(5),dp(10),dp(10),dp(10));main.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout contents=new LinearLayout(this);contents.setOrientation(1);scroll.addView(contents);
        View first=null;
        if(!resumeFolder.isEmpty()&&validFolder(resumeFolder)){
            contents.addView(text("继续浏览",20));
            Button last=card("▸  "+Uri.decode(resumeFolder.substring(resumeFolder.lastIndexOf('/',resumeFolder.length()-2)+1)).replace("/",""),"上次打开的位置",()->openFolder(resumeFolder));
            row(contents,last);first=last;
        }
        contents.addView(text("我的共享",22));
        if(shareNames.isEmpty())row(contents,button(serverHost.isEmpty()?"添加 SMB 服务器":"重新连接",()->{if(serverHost.isEmpty()){editing=false;showConnect();}else refreshHome();}));
        else{
            LinearLayout line=null;
            for(int i=0;i<shareNames.size();i++){
                if(i%3==0){line=new LinearLayout(this);line.setClipChildren(false);line.setClipToPadding(false);contents.addView(line,new LinearLayout.LayoutParams(-1,dp(100)));}
                String name=shareNames.get(i);Button tile=card("▰  "+name,serverHost,()->openFolder("smb://"+serverHost+"/"+SmbPaths.segment(name)+"/"));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(dp(5),dp(6),dp(5),dp(6));line.addView(tile,lp);if(first==null)first=tile;
                if(i==shareNames.size()-1)for(int j=(i%3)+1;j<3;j++)line.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
            }
        }
        row(contents,button("刷新共享",()->{if(!serverHost.isEmpty())refreshHome();else{editing=false;showConnect();}}));
        if(first!=null)first.requestFocus();else nav.getChildAt(2).requestFocus();
    }
    private Button card(String name,String sub,Runnable run){
        Button b=button(name+"\n"+sub,run);b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);b.setPadding(dp(18),dp(8),dp(12),dp(8));b.setTextSize(18);b.setMaxLines(3);b.setOnFocusChangeListener((v,f)->{GradientDrawable d=bg(f?0xff526f96:0xff293b50);if(f)d.setStroke(dp(2),0xffe2edff);v.setBackground(d);v.setElevation(f?dp(12):0);v.animate().scaleX(f?1.06f:1).scaleY(f?1.06f:1).setDuration(140).start();});b.setBackground(bg(0xff293b50));return b;
    }
    private boolean validFolder(String url){return url.startsWith("smb://"+serverHost+"/")&&url.endsWith("/")&&url.length()>("smb://"+serverHost+"/").length();}
    private void openFolder(String url){
        if(!validFolder(url))return;
        if(!guestMode&&password==null){editing=true;showConnect();return;}
        String base="smb://"+serverHost+"/";String relative=url.substring(base.length());int slash=relative.indexOf('/');if(slash<0)return;
        String chosen=SmbPaths.decode(relative.substring(0,slash));if(!shareNames.contains(chosen))return;
        cancelDiscovery();root=base+relative.substring(0,slash+1);homePage=false;sharePage=false;browse(url);
    }
    private void refreshHome(){
        if(serverHost.isEmpty())return;
        if(!guestMode&&password==null){connectionState="需要重新输入密码";if(connectionLabel!=null)connectionLabel.setText(serverHost+" · "+connectionState);editing=true;showConnect();return;}
        loadShares();
    }
    private void showServerList(){
        generation++;cancelDiscovery();homePage=false;sharePage=false;folder="";root="";
        LinearLayout l=page("网络共享");
        row(l,button("返回首页",()->showHome(false)));
        for(ServerStore.Profile p:store.all())row(l,card(p.host,p.guest?"匿名访问":"账号访问",()->{applyProfile(p);renderHome();refreshHome();}));
        row(l,button("添加服务器",()->{editing=false;showConnect();}));
    }
    private void showServerSettings(){
        generation++;cancelDiscovery();homePage=false;sharePage=false;folder="";root="";
        LinearLayout l=page("服务器设置");row(l,button("返回首页",()->showHome(false)));
        if(!serverHost.isEmpty()){
            l.addView(text(serverHost,20));
            row(l,button("修改连接",()->{editing=true;showConnect();}));
            row(l,button("移除服务器",()->new AlertDialog.Builder(this).setTitle("移除 "+serverHost+"？").setMessage("仅清除本机连接记录，不修改共享文件。").setPositiveButton("移除",(d,w)->{store.remove(serverHost);getPreferences(0).edit().remove("host").remove("share").remove("user").apply();closeSmb();serverHost="";shareNames.clear();resumeFolder="";showHome(true);}).setNegativeButton("取消",null).show()));
        }
    }
    private void showConnect(){
        playingScreen=false;homePage=false;sharePage=false;generation++;folder="";root="";
        LinearLayout l=page(editing?"修改服务器":"添加服务器");
        android.content.SharedPreferences pref=getPreferences(0);
        EditText host=field(l,"服务器 IP 或主机名",editing?serverHost:"",false);
        CheckBox guest=new CheckBox(this);guest.setText("匿名访问（Guest，无需密码）");guest.setTextColor(Color.WHITE);guest.setChecked(editing?guestMode:true);l.addView(guest);
        EditText u=field(l,"用户名",editing?activeLogin:"",false);
        EditText p=field(l,"密码",editing&&password!=null?password:"",true);
        u.setVisibility(guest.isChecked()?View.GONE:View.VISIBLE);p.setVisibility(guest.isChecked()?View.GONE:View.VISIBLE);
        guest.setOnCheckedChangeListener((v,on)->{u.setVisibility(on?View.GONE:View.VISIBLE);p.setVisibility(on?View.GONE:View.VISIBLE);if(on){u.setText("");p.setText("");}});
        status=text("选择服务器后自动列出共享目录",15);
        LinearLayout tools=new LinearLayout(this);tools.setOrientation(0);
        Button scan=button("扫描局域网",()->scanLan(host,u,p,guest));
        tools.addView(scan,new LinearLayout.LayoutParams(0,dp(48),1));
        Button connect=button("连接",()->connectServer(host,u,p,guest));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(48),1);sp.leftMargin=dp(12);tools.addView(connect,sp);
        row(l,tools);row(l,button("返回首页",()->showHome(true)));l.addView(status);if(host.getText().length()==0)scan.requestFocus();else connect.requestFocus();
    }
    private boolean validHost(String host){return host.matches("[A-Za-z0-9.-]+")&&!host.startsWith(".")&&!host.endsWith(".");}
    private Future<?> discovery;
    private AlertDialog discoveryDialog;
    private void cancelDiscovery(){
        if(discovery!=null){discovery.cancel(true);discovery=null;}
        if(discoveryDialog!=null){discoveryDialog.dismiss();discoveryDialog=null;}
    }
    private void scanLan(EditText host,EditText u,EditText p,CheckBox guest){
        cancelDiscovery();
        final int token=++generation;
        AlertDialog progress=new AlertDialog.Builder(this).setTitle("扫描局域网 SMB")
            .setMessage("正在寻找局域网 SMB 服务器…")
            .setNegativeButton("取消",(d,w)->{generation++;cancelDiscovery();}).create();
        progress.setOnCancelListener(d->{generation++;cancelDiscovery();});
        discoveryDialog=progress;progress.show();
        discovery=io.submit(()->{
            try{
                List<String> found=LanScanner.scan(this);
                ui.post(()->{
                    if(token!=generation||isFinishing()||isDestroyed())return;
                    progress.dismiss();discoveryDialog=null;discovery=null;
                    if(found.isEmpty()){status.setText("未发现服务器，可直接输入 IP 连接");return;}
                    AlertDialog choices=new AlertDialog.Builder(this).setTitle("选择 SMB 服务器")
                        .setItems(found.toArray(new String[0]),(d,i)->{
                            String ip=found.get(i);
                            if(!ip.equals(host.getText().toString().trim())){u.setText("");p.setText("");guest.setChecked(true);}
                            host.setText(ip);
                            ui.post(()->connectServer(host,u,p,guest));
                        }).setNegativeButton("返回",null).create();
                    discoveryDialog=choices;choices.show();
                });
            }catch(Exception e){ui.post(()->{if(token==generation&&!isFinishing()&&!isDestroyed()){progress.dismiss();discoveryDialog=null;discovery=null;status.setText("扫描不可用，请检查网络或手动输入 IP");}});}
        });
    }
    private void connectServer(EditText host,EditText u,EditText p,CheckBox guest){
        String h=host.getText().toString().trim(),login=u.getText().toString().trim();
        if(!validHost(h)){status.setText("请输入有效服务器 IP");return;}
        if(!guest.isChecked()&&login.isEmpty()){status.setText("请输入用户名，或启用匿名访问");return;}
        closeSmb();serverHost=h;guestMode=guest.isChecked();activeLogin=guestMode?"":login;domain="";user=guestMode?"guest":login;
        if(!guestMode&&login.contains("\\")){String[] split=login.split("\\\\",2);domain=split[0];user=split[1];}
        password=guestMode?"":p.getText().toString();root="";folder="";shareNames.clear();resumeFolder="";connectionState="正在连接…";
        renderHome();loadShares();
    }
    private void loadShares(){
        cancelDiscovery();homePage=true;sharePage=false;playingScreen=false;folder="";root="";
        int token=++generation;String h=serverHost;
        connectionState="正在连接…";if(connectionLabel!=null)connectionLabel.setText(h+" · "+connectionState);
        final boolean anonymous=guestMode;final String dom=domain,name=user,secret=password;
        discovery=io.submit(()->{
            try{
                Properties opts=new Properties();opts.setProperty("jcifs.smb.client.useUnicode","true");opts.setProperty("jcifs.smb.client.minVersion","SMB202");opts.setProperty("jcifs.smb.client.maxVersion","SMB311");opts.setProperty("jcifs.smb.client.connTimeout","5000");opts.setProperty("jcifs.smb.client.responseTimeout","8000");
                if(anonymous)opts.setProperty("jcifs.smb.client.ipcSigningEnforced","false");
                CIFSContext base=new BaseContext(new PropertyConfiguration(opts));
                CIFSContext context=anonymous?guestContext(base):base.withCredentials(new NtlmPasswordAuthenticator(dom,name,secret));
                ArrayList<String> names=new ArrayList<>();
                try(SmbFile server=new SmbFile("smb://"+h+"/",context)){
                    for(SmbFile f:server.listFiles()){try(SmbFile item=f){String n=item.getName();if(n.endsWith("/"))n=n.substring(0,n.length()-1);if(item.getType()==jcifs.SmbConstants.TYPE_SHARE&&!n.endsWith("$"))names.add(n);}}
                }finally{context.close();}
                Collections.sort(names,String.CASE_INSENSITIVE_ORDER);
                ui.post(()->{if(token!=generation||isFinishing()||isDestroyed())return;discovery=null;shareNames.clear();shareNames.addAll(names);connectionState="已连接";ServerStore.Profile profile=new ServerStore.Profile(h,anonymous,activeLogin);profile.shares.addAll(names);profile.lastFolder=resumeFolder;store.save(profile,secret);getPreferences(0).edit().remove("host").remove("share").remove("user").apply();renderHome();});
            }catch(Exception e){ui.post(()->{if(token==generation&&!isFinishing()&&!isDestroyed()){discovery=null;connectionState="未连接 · "+e.getClass().getSimpleName();if(connectionLabel!=null)connectionLabel.setText(h+" · "+connectionState);android.util.Log.w("PlayerLite","SMB share enumeration failed",e);}});}
        });
    }
    private void showShares(){generation++;cancelDiscovery();folder="";root="";renderHome();}
    private boolean isVideo(String n){return n.toLowerCase(Locale.ROOT).matches(".*\\.(mkv|mp4|m4v|avi|mov|ts|m2ts|webm|mpg|mpeg|wmv|flv|vob)$");}
    private boolean isSub(String n){return n.toLowerCase(Locale.ROOT).matches(".*\\.(srt|ass|ssa|sub|idx|vtt|sup)$");}
    private CIFSContext guestContext(CIFSContext base){return base.withCredentials(new NtlmPasswordAuthenticator("","guest","",NtlmPasswordAuthenticator.AuthenticationType.GUEST));}
    private void connectIfNeeded() throws Exception {if(smb!=null)return;Properties p=new Properties();p.setProperty("jcifs.smb.client.useUnicode","true");p.setProperty("jcifs.smb.client.minVersion","SMB202");p.setProperty("jcifs.smb.client.maxVersion","SMB311");p.setProperty("jcifs.smb.client.connTimeout","8000");p.setProperty("jcifs.smb.client.responseTimeout","12000");BaseContext base=new BaseContext(new PropertyConfiguration(p));smb=guestMode?guestContext(base):base.withCredentials(new NtlmPasswordAuthenticator(domain,user,password));}
    private void browse(String target){homePage=false;playingScreen=false;int token=++generation;LinearLayout l=page("共享文件");l.addView(text("正在读取…",18));io.execute(()->{try{connectIfNeeded();ArrayList<Entry> data=new ArrayList<>();try(SmbFile dir=SmbPaths.open(target,smb)){for(SmbFile f:dir.listFiles()){try(SmbFile item=f){String n=item.getName();boolean d=item.isDirectory();if(d||isVideo(n)||isSub(n))data.add(new Entry(n,SmbPaths.child(target,n,d),d));}}}data.sort(Comparator.<Entry,Boolean>comparing(e->!e.dir).thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER));ui.post(()->{if(token!=generation)return;folder=target;resumeFolder=target;connectionState="已连接";entries=data;store.saveFolder(serverHost,target);showFiles();});}catch(Exception e){ui.post(()->{if(token==generation){LinearLayout error=page("无法连接共享");error.addView(text("连接失败："+e.getClass().getSimpleName()+" · "+(e instanceof jcifs.smb.SmbException?String.format(Locale.ROOT,"0x%08X",((jcifs.smb.SmbException)e).getNtStatus()):"请检查访问权限与网络"),18));android.util.Log.w("PlayerLite","SMB browse failed",e);row(error,button("返回",()->{closeSmb();showShares();}));}});}});}
    private void closeSmb(){CIFSContext old=smb;smb=null;if(old!=null)io.execute(()->{try{old.close();}catch(Exception ignored){}});}
    private void showFiles(){playingScreen=false;LinearLayout l=page("共享文件");l.addView(text(Uri.decode(folder),15));LinearLayout nav=new LinearLayout(this);nav.setOrientation(0);nav.addView(button("返回上级",()->{if(folder.equals(root)){showShares();}else{String s=folder.endsWith("/")?folder.substring(0,folder.length()-1):folder;String parent=s.substring(0,s.lastIndexOf('/')+1);browse(parent.startsWith(root)?parent:root);}}),new LinearLayout.LayoutParams(0,dp(44),1));nav.addView(button("刷新",()->browse(folder)),new LinearLayout.LayoutParams(0,dp(44),1));l.addView(nav);ListView list=new ListView(this);ArrayList<Entry> visible=new ArrayList<>();ArrayList<String> names=new ArrayList<>();for(Entry e:entries)if(e.dir||isVideo(e.name)){visible.add(e);names.add((e.dir?"▸  ":"▶  ")+e.name);}list.setDivider(null);list.setDividerHeight(dp(5));list.setClipToPadding(false);list.setPadding(dp(4),dp(8),dp(4),dp(8));list.setSelector(bg(0xff526f96));list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,names){@Override public View getView(int pos,View recycled,android.view.ViewGroup parent){TextView t=(TextView)super.getView(pos,recycled,parent);t.setTextSize(18);t.setTextColor(0xffeff5ff);t.setPadding(dp(20),dp(12),dp(20),dp(12));t.setMinHeight(dp(52));return t;}});list.setOnItemClickListener((a,v,pos,id)->{Entry e=visible.get(pos);if(e.dir)browse(e.url);else prepare(e);});l.addView(list,new LinearLayout.LayoutParams(-1,0,1));if(!visible.isEmpty())list.requestFocus();else l.addView(text("没有视频或文件夹",16));}
    private String stem(String n){int i=n.lastIndexOf('.');return (i>0?n.substring(0,i):n).toLowerCase(Locale.ROOT);}
    private boolean match(Entry sub,Entry movie){String a=stem(sub.name),b=stem(movie.name);return a.equals(b)||a.startsWith(b+".")||a.startsWith(b+"_");}
    private File fetchSub(Entry e,File dir) throws Exception {String safe=e.name.replaceAll("[^\\p{L}\\p{N}._ -]","_");if(safe.equals(".")||safe.equals(".."))throw new IOException();File out=new File(dir,safe);try(SmbFile remote=SmbPaths.open(e.url,smb);InputStream in=remote.getInputStream();OutputStream dest=new FileOutputStream(out)){byte[] b=new byte[32768];int n;long total=0;while((n=in.read(b))!=-1){total+=n;if(total>32L*1024*1024)throw new IOException("subtitle too large");dest.write(b,0,n);}}catch(Exception ex){out.delete();throw ex;}return out;}
    private void prepare(Entry e){int token=++generation;ArrayList<Entry> all=new ArrayList<>(entries);LinearLayout l=page("正在打开影片…");l.addView(text(e.name,20));io.execute(()->{ArrayList<File> subs=new ArrayList<>();File dir=new File(getCacheDir(),"subs-"+token);dir.mkdirs();for(Entry s:all)if(!s.dir&&isSub(s.name)&&match(s,e)){try{File f=fetchSub(s,dir);if(!s.name.toLowerCase(Locale.ROOT).endsWith(".sub")||all.stream().noneMatch(x->x.name.equalsIgnoreCase(stem(s.name)+".idx")))subs.add(f);}catch(Exception ignored){}}ui.post(()->{if(token==generation)startVideo(e,subs);});});}
    private void startVideo(Entry e,ArrayList<File> subs){
        releasePlayer();video=e.url;playingScreen=true;subtitlesAdded.clear();playbackStarted=false;buffering=true;ended=false;trackMenu=false;pendingSeek=-1;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(Color.BLACK);
        VLCVideoLayout output=new VLCVideoLayout(this);frame.addView(output,new FrameLayout.LayoutParams(-1,-1));
        controls=new FrameLayout(this);controls.setFocusable(false);
        LinearLayout bar=new LinearLayout(this);bar.setOrientation(1);bar.setPadding(dp(42),dp(64),dp(42),dp(26));
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x00000000,0xa6000000,0xeb000000}));
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info=new LinearLayout(this);info.setOrientation(1);header.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        TextView title=text(e.name.replaceFirst("(?i)\\.(mkv|mp4|m4v|avi|mov|ts|m2ts|webm|mpg|mpeg|wmv|flv|vob)$",""),23);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);info.addView(title);
        playbackState=text("正在缓冲…",13);playbackState.setTextColor(0xffc4c6cc);info.addView(playbackState);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);header.addView(actions);
        ControlButton play=new ControlButton(0,"播放或暂停",()->toggle());playToggle=play;
        ControlButton sub=new ControlButton(1,"字幕",()->subtitleMenu());
        ControlButton audio=new ControlButton(2,"音轨",()->tracks(false));
        ControlButton more=new ControlButton(3,"更多选项",()->moreMenu());
        ControlButton[] buttons={play,sub,audio,more};
        for(ControlButton b:buttons){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(48),dp(48));lp.leftMargin=dp(8);actions.addView(b,lp);}
        bar.addView(header,new LinearLayout.LayoutParams(-1,-2));
        timeline=new Timeline();timeline.setId(View.generateViewId());timeline.setFocusable(true);timeline.setContentDescription("播放进度，左右方向键快退或快进，OK 播放暂停");
        timeline.setOnFocusChangeListener((v,f)->{timeline.invalidate();if(f)scheduleHide();});
        timeline.setOnClickListener(v->toggle());bar.addView(timeline,new LinearLayout.LayoutParams(-1,dp(34)));
        for(int n=0;n<buttons.length;n++){ControlButton b=buttons[n];b.setNextFocusLeftId(buttons[Math.max(0,n-1)].getId());b.setNextFocusRightId(buttons[Math.min(buttons.length-1,n+1)].getId());b.setNextFocusDownId(timeline.getId());b.setNextFocusUpId(b.getId());}
        timeline.setNextFocusUpId(play.getId());timeline.setNextFocusDownId(timeline.getId());
        LinearLayout times=new LinearLayout(this);times.setGravity(Gravity.CENTER_VERTICAL);
        time=text("00:00",14);time.setTypeface(Typeface.MONOSPACE);remaining=text("−00:00",14);remaining.setTypeface(Typeface.MONOSPACE);remaining.setGravity(Gravity.END);
        times.addView(time,new LinearLayout.LayoutParams(0,-2,1));times.addView(remaining,new LinearLayout.LayoutParams(0,-2,1));bar.addView(times);
        controls.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));frame.addView(controls,new FrameLayout.LayoutParams(-1,-1));
        setContentView(frame);timeline.requestFocus();
        try{
            vlc=new LibVLC(this,new ArrayList<>(Arrays.asList("--network-caching=3000","--file-caching=1000","--no-video-title-show","--no-sub-autodetect-file")));
            player=new MediaPlayer(vlc);player.attachViews(output,null,true,false);
            Media m=new Media(vlc,Uri.parse(e.url));m.setHWDecoderEnabled(true,false);
            if(guestMode){m.addOption(":smb-user=guest");m.addOption(":smb-pwd=");}
            else if(!user.isEmpty()){m.addOption(":smb-user="+user);m.addOption(":smb-pwd="+password);if(!domain.isEmpty())m.addOption(":smb-domain="+domain);}
            player.setMedia(m);m.release();
            final MediaPlayer session=player;final String mediaKey=video;
            player.setEventListener(ev->{final int type=ev.type;final float pct=type==MediaPlayer.Event.Buffering?ev.getBuffering():100;ui.post(()->{
                if(!playingScreen||player!=session)return;
                if(type==MediaPlayer.Event.Playing){buffering=false;if(!playbackStarted){playbackStarted=true;long resume=getPreferences(0).getLong("resume:"+mediaKey,0);if(resume>0&&session.isSeekable()&&(session.getLength()<=0||resume<session.getLength()-3000))session.setTime(resume);for(File f:subs)if(subtitlesAdded.add(f.getAbsolutePath()))session.addSlave(IMedia.Slave.Type.Subtitle,Uri.fromFile(f),false);}refreshPlayback();scheduleHide();}
                else if(type==MediaPlayer.Event.Paused){buffering=false;showControls(false);}
                else if(type==MediaPlayer.Event.Buffering){boolean was=buffering;buffering=pct<99.9f;if(buffering){if(!was)showControls(false);ui.removeCallbacks(hideLater);}else if(was)scheduleHide();refreshPlayback();}
                else if(type==MediaPlayer.Event.EndReached){ended=true;getPreferences(0).edit().remove("resume:"+mediaKey).apply();stopAndBrowse();}
                else if(type==MediaPlayer.Event.EncounteredError){buffering=false;showControls(false);if(playbackState!=null)playbackState.setText("播放失败 · 请检查网络或文件格式");Toast.makeText(this,"播放失败，请检查 SMB 网络或文件格式",Toast.LENGTH_LONG).show();}
            });});
            player.play();ui.removeCallbacks(tick);ui.post(tick);
        }catch(Exception ex){releasePlayer();Toast.makeText(this,"播放引擎启动失败",Toast.LENGTH_LONG).show();showFiles();}
    }
    private String format(long ms){long s=Math.max(0,ms/1000);return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,(s/60)%60,s%60):String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
    private void refreshPlayback(){
        if(player==null||time==null)return;long duration=player.getLength(),position=pendingSeek>=0?pendingSeek:Math.max(0,player.getTime());
        time.setText(format(position));remaining.setText(duration>0?"−"+format(Math.max(0,duration-position)):"--:--");
        playbackState.setText(pendingSeek>=0?"定位至 "+format(position):buffering?"正在缓冲…":player.isPlaying()?"正在播放":"已暂停");
        if(timeline!=null)timeline.invalidate();if(playToggle!=null)playToggle.invalidate();
    }
    private void showControls(boolean focusTimeline){if(controls==null)return;controls.animate().cancel();controls.setAlpha(1f);controls.setVisibility(View.VISIBLE);if(focusTimeline||controls.findFocus()==null)timeline.requestFocus();refreshPlayback();scheduleHide();}
    private void hideControls(){if(controls==null||trackMenu)return;ui.removeCallbacks(hideLater);controls.setVisibility(View.INVISIBLE);controls.clearFocus();}
    private void scheduleHide(){ui.removeCallbacks(hideLater);if(playingScreen&&player!=null&&player.isPlaying()&&!buffering&&!trackMenu&&pendingSeek<0)ui.postDelayed(hideLater,4500);}
    private void toggle(){if(player==null)return;if(pendingSeek>=0){ui.removeCallbacks(commitSeek);commitSeek.run();}if(player.isPlaying())player.pause();else player.play();showControls(false);}
    private void seek(long amount){if(player==null||!player.isSeekable()||player.getLength()<=0)return;long from=pendingSeek>=0?pendingSeek:Math.max(0,player.getTime());pendingSeek=Math.max(0,Math.min(player.getLength()-1,from+amount));showControls(true);ui.removeCallbacks(commitSeek);ui.postDelayed(commitSeek,220);}
    private void seekTo(float fraction){if(player==null||!player.isSeekable()||player.getLength()<=0)return;pendingSeek=(long)(Math.max(0,Math.min(1,fraction))*Math.max(0,player.getLength()-1));refreshPlayback();ui.removeCallbacks(commitSeek);ui.postDelayed(commitSeek,220);}
    private class Timeline extends View{
        final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Timeline(){super(MainActivity.this);setClickable(true);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float x=dp(7),r=getWidth()-dp(7),y=getHeight()/2f,h=dp(hasFocus()?5:3);long duration=player==null?0:player.getLength(),pos=pendingSeek>=0?pendingSeek:player==null?0:Math.max(0,player.getTime());float f=duration>0?(float)Math.max(0,Math.min(1,(double)pos/duration)):0;float cursor=x+(r-x)*f;
            p.setColor(0x66ffffff);c.drawRoundRect(x,y-h/2,r,y+h/2,h/2,h/2,p);p.setColor(Color.WHITE);c.drawRoundRect(x,y-h/2,cursor,y+h/2,h/2,h/2,p);c.drawCircle(cursor,y,dp(hasFocus()?6:3),p);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e){int action=e.getActionMasked();if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){requestFocus();seekTo((e.getX()-dp(7))/Math.max(1,getWidth()-dp(14)));if(action==MotionEvent.ACTION_UP){ui.removeCallbacks(commitSeek);commitSeek.run();}return true;}return super.onTouchEvent(e);}
    }
    private class ControlButton extends View{
        final int kind;final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        ControlButton(int kind,String label,Runnable action){super(MainActivity.this);this.kind=kind;setId(View.generateViewId());setFocusable(true);setClickable(true);setContentDescription(label);setOnClickListener(v->{showControls(false);action.run();});setOnFocusChangeListener((v,f)->{invalidate();animate().scaleX(f?1.08f:1).scaleY(f?1.08f:1).setDuration(110).start();scheduleHide();});}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float cx=getWidth()/2f,cy=getHeight()/2f;float scale=dp(24)/24f;c.save();c.translate(cx,cy);c.scale(scale,scale);p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(hasFocus()?0xfff5f5f7:0x533c4048);c.drawCircle(0,0,21,p);p.setColor(hasFocus()?0xff111318:Color.WHITE);p.setStrokeWidth(1.8f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            if(kind==0){if(player!=null&&player.isPlaying()){c.drawRoundRect(-6,-8,-2,8,1,1,p);c.drawRoundRect(2,-8,6,8,1,1,p);}else{android.graphics.Path path=new android.graphics.Path();path.moveTo(-5,-9);path.lineTo(9,0);path.lineTo(-5,9);path.close();c.drawPath(path,p);}}
            else if(kind==1){p.setStyle(android.graphics.Paint.Style.STROKE);c.drawRoundRect(-10,-8,10,6,3,3,p);c.drawLine(-6,6,-6,10,p);c.drawLine(-6,10,-1,6,p);c.drawLine(-5,-1,-1,-1,p);c.drawLine(2,-1,6,-1,p);p.setStyle(android.graphics.Paint.Style.FILL);}
            else if(kind==2){android.graphics.Path path=new android.graphics.Path();path.moveTo(-10,-3);path.lineTo(-6,-3);path.lineTo(-1,-8);path.lineTo(-1,8);path.lineTo(-6,3);path.lineTo(-10,3);path.close();c.drawPath(path,p);p.setStyle(android.graphics.Paint.Style.STROKE);c.drawArc(-5,-6,7,6,-65,130,false,p);c.drawArc(-8,-10,13,10,-60,120,false,p);p.setStyle(android.graphics.Paint.Style.FILL);}
            else for(int k=-1;k<=1;k++)c.drawCircle(k*6,0,1.7f,p);c.restore();}
    }
    private void playbackDialog(AlertDialog d){trackMenu=true;ui.removeCallbacks(hideLater);d.setOnDismissListener(v->{trackMenu=false;immersive();showControls(false);});d.show();if(d.getWindow()!=null)d.getWindow().setBackgroundDrawable(bg(0xff20242b));}
    private void subtitleMenu(){playbackDialog(new AlertDialog.Builder(this).setTitle("字幕").setItems(new String[]{"字幕轨道","选择外挂字幕"},(d,i)->ui.post(()->{if(i==0)tracks(true);else manualSubtitle();})).setNegativeButton("返回",null).create());}
    private void moreMenu(){playbackDialog(new AlertDialog.Builder(this).setTitle("播放选项").setItems(new String[]{"跳转到时间","字幕","音轨","退出播放"},(d,i)->ui.post(()->{if(!playingScreen||player==null)return;if(i==0)jumpToTime();else if(i==1)subtitleMenu();else if(i==2)tracks(false);else stopAndBrowse();})).setNegativeButton("返回",null).create());}
    private void jumpToTime(){
        if(player==null||!player.isSeekable()||player.getLength()<=0){Toast.makeText(this,"当前影片暂不支持时间跳转",Toast.LENGTH_SHORT).show();return;}
        final MediaPlayer session=player;final long duration=session.getLength();
        final SeekTime selected=new SeekTime(duration,pendingSeek>=0?pendingSeek:session.getTime());
        final LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(26),dp(12),dp(26),dp(18));
        TextView total=text("影片时长  "+format(duration),15);total.setTextColor(0xffb8c6d6);panel.addView(total);
        LinearLayout fields=new LinearLayout(this);fields.setGravity(Gravity.CENTER);panel.addView(fields,new LinearLayout.LayoutParams(-1,dp(104)));
        final Button[] cells=new Button[3];final String[] units={"时","分","秒"};
        final Runnable update=()->{for(int i=0;i<3;i++){String number=String.format(Locale.ROOT,"%02d",selected.part(i));cells[i].setText("⌃\n"+number+" "+units[i]+"\n⌄");cells[i].setContentDescription(units[i]+" "+number+"，上下调整");}};
        for(int i=0;i<3;i++){
            final int index=i;Button cell=new Button(this);cells[i]=cell;cell.setId(View.generateViewId());cell.setAllCaps(false);cell.setTextColor(Color.WHITE);cell.setTextSize(21);cell.setTypeface(Typeface.MONOSPACE);cell.setGravity(Gravity.CENTER);cell.setPadding(0,0,0,0);cell.setBackground(bg(0xff303843));
            cell.setOnFocusChangeListener((v,f)->{GradientDrawable d=bg(f?0xffe9edf3:0xff303843);cell.setTextColor(f?0xff15191f:Color.WHITE);if(f)d.setStroke(dp(2),Color.WHITE);cell.setBackground(d);});
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(90),1);cp.setMargins(dp(4),0,dp(4),0);fields.addView(cell,cp);
            cell.setOnKeyListener((v,key,event)->{if(key!=KeyEvent.KEYCODE_DPAD_UP&&key!=KeyEvent.KEYCODE_DPAD_DOWN)return false;if(event.getAction()==KeyEvent.ACTION_DOWN){int step=index==0?1:event.getRepeatCount()>10?10:1;selected.adjust(index,key==KeyEvent.KEYCODE_DPAD_UP?step:-step);update.run();}return true;});
        }
        TextView hint=text("左右切换时、分、秒 · 上下调整 · OK 下一项",13);hint.setTextColor(0xffbdc7d4);hint.setGravity(Gravity.CENTER);panel.addView(hint);
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.END);panel.addView(actions,new LinearLayout.LayoutParams(-1,dp(52)));
        Button cancel=button("取消",()->{}),go=button("跳转",()->{});cancel.setId(View.generateViewId());go.setId(View.generateViewId());
        LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(dp(116),dp(44));ap.setMargins(dp(6),dp(5),0,0);actions.addView(cancel,ap);LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(116),dp(44));gp.setMargins(dp(6),dp(5),0,0);actions.addView(go,gp);
        final AlertDialog d=new AlertDialog.Builder(this).setTitle("跳转到时间").setView(panel).create();
        cancel.setOnClickListener(v->d.dismiss());go.setOnClickListener(v->{
            if(!playingScreen||player!=session||!session.isSeekable()||session.getLength()<=0){d.dismiss();return;}
            ui.removeCallbacks(commitSeek);pendingSeek=-1;session.setTime(Math.min(selected.millis(),Math.max(0,session.getLength()-1)));d.dismiss();showControls(true);scheduleHide();
        });
        for(int i=0;i<3;i++){final int index=i;Button cell=cells[i];View next=i==2?go:cells[i+1];cell.setNextFocusLeftId(i==0?cell.getId():cells[i-1].getId());cell.setNextFocusRightId(next.getId());cell.setOnClickListener(v->next.requestFocus());}
        go.setNextFocusLeftId(cancel.getId());go.setNextFocusUpId(cells[2].getId());go.setNextFocusRightId(go.getId());cancel.setNextFocusRightId(go.getId());cancel.setNextFocusLeftId(cells[2].getId());cancel.setNextFocusUpId(cells[2].getId());
        update.run();playbackDialog(d);cells[1].requestFocus();
    }
    private void tracks(boolean sub){if(player==null)return;MediaPlayer.TrackDescription[] tracks=sub?player.getSpuTracks():player.getAudioTracks();if(tracks==null||tracks.length==0){Toast.makeText(this,"没有可选轨道",Toast.LENGTH_SHORT).show();return;}String[] names=new String[tracks.length];int selected=-1;int current=sub?player.getSpuTrack():player.getAudioTrack();for(int i=0;i<tracks.length;i++){names[i]=tracks[i].id==-1?"关闭":tracks[i].name;if(tracks[i].id==current)selected=i;}playbackDialog(new AlertDialog.Builder(this).setTitle(sub?"字幕轨道":"音轨").setSingleChoiceItems(names,selected,(dialog,index)->{if(player!=null){if(sub)player.setSpuTrack(tracks[index].id);else player.setAudioTrack(tracks[index].id);}dialog.dismiss();}).setNegativeButton("返回",null).create());}
    private void manualSubtitle(){ArrayList<Entry> files=new ArrayList<>();for(Entry e:entries)if(!e.dir&&isSub(e.name))files.add(e);if(files.isEmpty()){Toast.makeText(this,"当前目录没有外挂字幕",Toast.LENGTH_SHORT).show();return;}String[] names=files.stream().map(e->e.name).toArray(String[]::new);int token=generation;playbackDialog(new AlertDialog.Builder(this).setTitle("选择 SMB 外挂字幕").setItems(names,(d,i)->io.execute(()->{try{File dir=new File(getCacheDir(),"subs-"+token);dir.mkdirs();File f=fetchSub(files.get(i),dir);ui.post(()->{if(player!=null&&playingScreen&&generation==token)player.addSlave(IMedia.Slave.Type.Subtitle,Uri.fromFile(f),true);});}catch(Exception e){ui.post(()->Toast.makeText(this,"字幕读取失败",Toast.LENGTH_SHORT).show());}})).setNegativeButton("返回",null).create());}
    private void releasePlayer(){ui.removeCallbacks(tick);ui.removeCallbacks(hideLater);ui.removeCallbacks(commitSeek);pendingSeek=-1;trackMenu=false;if(player!=null){long t=player.getTime();if(!ended&&t>0&&!video.isEmpty())getPreferences(0).edit().putLong("resume:"+video,t).apply();player.setEventListener(null);player.stop();player.detachViews();player.release();player=null;}if(vlc!=null){vlc.release();vlc=null;}getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    private void stopAndBrowse(){playingScreen=false;generation++;releasePlayer();showFiles();}
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(!playingScreen||player==null||trackMenu)return super.dispatchKeyEvent(e);
        int code=e.getKeyCode();boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
        boolean ok=code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER||code==KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean left=code==KeyEvent.KEYCODE_DPAD_LEFT,right=code==KeyEvent.KEYCODE_DPAD_RIGHT;
        if(code==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||code==KeyEvent.KEYCODE_MEDIA_PLAY||code==KeyEvent.KEYCODE_MEDIA_PAUSE){if(down&&e.getRepeatCount()==0){if(code==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)toggle();else if(code==KeyEvent.KEYCODE_MEDIA_PLAY){player.play();showControls(false);}else{player.pause();showControls(false);}}return true;}
        if(code==KeyEvent.KEYCODE_MEDIA_REWIND||code==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD){if(down)seek(code==KeyEvent.KEYCODE_MEDIA_REWIND?-10000:10000);return true;}
        if(controls.getVisibility()!=View.VISIBLE){
            if(ok||left||right||code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN){if(down){if(ok){if(e.getRepeatCount()==0)toggle();}else if(left||right)seek(left?-10000:10000);else showControls(true);}return true;}
        }
        if((left||right)&&(getCurrentFocus()==timeline||pendingSeek>=0)){if(down){long step=e.getRepeatCount()>12?60000:e.getRepeatCount()>4?30000:10000;seek(left?-step:step);}return true;}
        if(ok&&getCurrentFocus()==timeline){if(down&&e.getRepeatCount()==0)toggle();return true;}
        if(down&&(left||right||ok||code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN))scheduleHide();
        return super.dispatchKeyEvent(e);
    }
    @Override public void onBackPressed(){if(playingScreen){if(controls.getVisibility()==View.VISIBLE){hideControls();return;}stopAndBrowse();}else if(!folder.isEmpty()&&smb!=null){if(folder.equals(root)){showShares();}else{String s=folder.substring(0,folder.length()-(folder.endsWith("/")?1:0));browse(s.substring(0,s.lastIndexOf('/')+1));}}else if(!homePage){showHome(false);}else super.onBackPressed();}
    @Override protected void onStop(){super.onStop();if(discovery!=null||discoveryDialog!=null){generation++;cancelDiscovery();if(homePage&&connectionLabel!=null){connectionState="待连接";connectionLabel.setText(serverHost+" · "+connectionState);}}if(playingScreen){playingScreen=false;releasePlayer();showFiles();}}
    @Override protected void onResume(){super.onResume();if(homePage&&!serverHost.isEmpty()&&connectionState.equals("待连接"))refreshHome();}
    @Override protected void onDestroy(){generation++;cancelDiscovery();releasePlayer();closeSmb();io.shutdown();super.onDestroy();}
}
