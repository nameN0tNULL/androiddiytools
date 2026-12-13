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
    private TextView status, time; private boolean playingScreen=false; private int generation=0;
    private final Set<String> subtitlesAdded=new HashSet<>();
    private final Runnable tick=new Runnable(){public void run(){if(player!=null&&playingScreen&&time!=null){time.setText(format(player.getTime())+" / "+format(player.getLength()));ui.postDelayed(this,1000);}}};
    private static class Entry { String name,url; boolean dir; Entry(String n,String u,boolean d){name=n;url=u;dir=d;} }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void immersive(){getWindow().getDecorView().setSystemUiVisibility(5894);}
    @Override public void onCreate(Bundle b){super.onCreate(b);immersive();showConnect();}
    private GradientDrawable bg(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(10));return d;}
    private TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextColor(Color.WHITE);t.setTextSize(size);return t;}
    private LinearLayout page(String title){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(42),dp(24),dp(42),dp(22));l.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff32465f,0xff101721}));TextView h=text(title,28);h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);l.addView(h);setContentView(l);return l;}
    private Button button(String title,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(16);b.setTextColor(Color.WHITE);b.setBackground(bg(0xff283548));b.setFocusable(true);b.setOnFocusChangeListener((v,f)->{v.setBackground(bg(f?0xff477ab5:0xff283548));v.animate().scaleX(f?1.035f:1f).scaleY(f?1.035f:1f).setDuration(120).start();});b.setOnClickListener(v->action.run());return b;}
    private void row(LinearLayout l,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.setMargins(0,dp(5),0,dp(5));l.addView(v,p);}
    private EditText field(LinearLayout l,String hint,String value,boolean secret){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setText(value);e.setTextColor(Color.WHITE);e.setHintTextColor(0xffa8b5c9);e.setTextSize(17);if(secret)e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);row(l,e);return e;}
    private void showConnect(){
        playingScreen=false;generation++;
        LinearLayout l=page("Player Lite  ·  SMB");
        android.content.SharedPreferences pref=getPreferences(0);
        EditText host=field(l,"服务器地址（IP 或主机名）",pref.getString("host",""),false);
        EditText share=field(l,"共享名称 / 子目录",pref.getString("share",""),false);
        CheckBox guest=new CheckBox(this);guest.setText("访客 / 匿名访问（无需密码）");guest.setTextColor(Color.WHITE);guest.setChecked(pref.getBoolean("guest",pref.getString("user","").isEmpty()||pref.getString("user","").equalsIgnoreCase("guest")));l.addView(guest);
        EditText u=field(l,"用户名",pref.getString("user",""),false);
        EditText p=field(l,"密码（仅本次会话）",password,true);
        u.setEnabled(!guest.isChecked());p.setEnabled(!guest.isChecked());
        guest.setOnCheckedChangeListener((v,on)->{u.setEnabled(!on);p.setEnabled(!on);if(on){u.setText("");p.setText("");}});
        status=text("SMB2/3 · 只读 · 无媒体库扫描",14);
        LinearLayout tools=new LinearLayout(this); tools.setOrientation(0);
        Button scan=button("扫描局域网 SMB",()->scanLan(host,share,u,p,guest));
        tools.addView(scan,new LinearLayout.LayoutParams(0,dp(48),1));
        Button shares=button("浏览共享目录",()->listShares(host,share,u,p,guest));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(48),1);sp.leftMargin=dp(12);tools.addView(shares,sp);
        row(l,tools);
        row(l,button("连接共享",()->{
            String h=host.getText().toString().trim(),s=share.getText().toString().trim();
            if(!validHost(h)||s.isEmpty()){status.setText("请输入有效服务器和共享名称");return;}
            StringBuilder path=new StringBuilder("smb://"+h+"/");
            for(String part:s.split("/")){if(part.isEmpty()||part.equals(".")||part.equals("..")){status.setText("共享路径无效");return;}path.append(Uri.encode(part)).append('/');}
            guestMode=guest.isChecked()||u.getText().toString().trim().isEmpty();
            String login=guestMode?"":u.getText().toString().trim();domain="";user=guestMode?"guest":login;
            if(login.contains("\\")){String[] split=login.split("\\\\",2);domain=split[0];user=split[1];}
            password=guestMode?"":p.getText().toString();closeSmb();folder="";
            pref.edit().putString("host",h).putString("share",s).putString("user",login).putBoolean("guest",guestMode).apply();
            root=path.toString();browse(root);
        }));
        l.addView(status);scan.requestFocus();
    }
    private boolean validHost(String host){return host.matches("[A-Za-z0-9.-]+")&&!host.startsWith(".")&&!host.endsWith(".");}
    private Future<?> discovery;
    private AlertDialog discoveryDialog;
    private void cancelDiscovery(){
        if(discovery!=null){discovery.cancel(true);discovery=null;}
        if(discoveryDialog!=null){discoveryDialog.dismiss();discoveryDialog=null;}
    }
    private void scanLan(EditText host,EditText share,EditText u,EditText p,CheckBox guest){
        cancelDiscovery();
        final int token=++generation;
        AlertDialog progress=new AlertDialog.Builder(this).setTitle("扫描局域网 SMB")
            .setMessage("正在检测本机所在 IPv4 网段的 SMB 端口（TCP 445）…")
            .setNegativeButton("取消",(d,w)->{generation++;cancelDiscovery();}).create();
        progress.setOnCancelListener(d->{generation++;cancelDiscovery();});
        discoveryDialog=progress;progress.show();
        discovery=io.submit(()->{
            try{
                List<String> found=LanScanner.scan(this);
                ui.post(()->{
                    if(token!=generation||isFinishing()||isDestroyed())return;
                    progress.dismiss();discoveryDialog=null;discovery=null;
                    if(found.isEmpty()){status.setText("未发现 TCP 445 开放的设备，可手动输入地址");return;}
                    String[] labels=found.toArray(new String[0]);
                    AlertDialog choices=new AlertDialog.Builder(this).setTitle("发现 "+found.size()+" 个可能的 SMB 服务器")
                        .setItems(labels,(d,i)->{
                            String ip=found.get(i);
                            if(!ip.equals(host.getText().toString().trim())){share.setText("");u.setText("");p.setText("");guest.setChecked(true);}
                            host.setText(ip);share.requestFocus();
                            status.setText("已选择 "+ip+"，正在浏览共享目录");
                            ui.post(()->listShares(host,share,u,p,guest));
                        }).setNegativeButton("关闭",null).create();
                    discoveryDialog=choices;choices.show();
                });
            }catch(Exception e){ui.post(()->{if(token==generation&&!isFinishing()&&!isDestroyed()){progress.dismiss();discoveryDialog=null;discovery=null;status.setText("扫描不可用，请确认 Wi-Fi 或有线网络已连接");}});}
        });
    }
    private void listShares(EditText host,EditText share,EditText u,EditText p,CheckBox guest){
        final boolean anonymous=guest.isChecked()||u.getText().toString().trim().isEmpty();
        String h=host.getText().toString().trim(), login=anonymous?"":u.getText().toString().trim(), secret=anonymous?"":p.getText().toString();
        if(!validHost(h)){status.setText("请先选择或输入服务器");return;}
        cancelDiscovery();int token=++generation;
        AlertDialog progress=new AlertDialog.Builder(this).setTitle("浏览共享目录").setMessage("正在读取 "+h+" 的共享列表…")
            .setNegativeButton("取消",(d,w)->{generation++;cancelDiscovery();}).create();
        progress.setOnCancelListener(d->{generation++;cancelDiscovery();});discoveryDialog=progress;progress.show();
        discovery=io.submit(()->{
            try{
                Properties opts=new Properties();opts.setProperty("jcifs.smb.client.minVersion","SMB202");opts.setProperty("jcifs.smb.client.maxVersion","SMB311");opts.setProperty("jcifs.smb.client.connTimeout","5000");opts.setProperty("jcifs.smb.client.responseTimeout","8000");
                // Guest sessions lack an IPC signing key; only relax the IPC requirement for explicitly selected guest enumeration.
                if(anonymous)opts.setProperty("jcifs.smb.client.ipcSigningEnforced","false");
                String dom="",name=login;if(login.contains("\\")){String[] split=login.split("\\\\",2);dom=split[0];name=split[1];}
                CIFSContext base=new BaseContext(new PropertyConfiguration(opts));
                CIFSContext context=anonymous?guestContext(base):base.withCredentials(new NtlmPasswordAuthenticator(dom,name,secret));
                ArrayList<String> names=new ArrayList<>();
                try(SmbFile server=new SmbFile("smb://"+h+"/",context)){
                    for(SmbFile f:server.listFiles()){try(SmbFile item=f){String n=item.getName();if(n.endsWith("/"))n=n.substring(0,n.length()-1);if(item.getType()==jcifs.SmbConstants.TYPE_SHARE&&!n.endsWith("$"))names.add(n);}}
                }finally{context.close();}
                Collections.sort(names,String.CASE_INSENSITIVE_ORDER);
                ui.post(()->{if(token!=generation||isFinishing()||isDestroyed())return;progress.dismiss();discoveryDialog=null;discovery=null;
                    if(names.isEmpty()){status.setText("没有可列出的共享，请手动输入共享名称");return;}
                    AlertDialog choices=new AlertDialog.Builder(this).setTitle("选择共享目录").setItems(names.toArray(new String[0]),(d,i)->{share.setText(names.get(i));status.setText("已选择共享，点击连接共享");}).setNegativeButton("取消",null).create();discoveryDialog=choices;choices.show();});
            }catch(Exception e){ui.post(()->{if(token==generation&&!isFinishing()&&!isDestroyed()){progress.dismiss();discoveryDialog=null;discovery=null;status.setText("共享枚举失败："+e.getClass().getSimpleName()+"。可手动输入共享名称。"); android.util.Log.w("PlayerLite","SMB share enumeration failed",e);}});}
        });
    }
    private boolean isVideo(String n){return n.toLowerCase(Locale.ROOT).matches(".*\\.(mkv|mp4|m4v|avi|mov|ts|m2ts|webm|mpg|mpeg|wmv|flv|vob)$");}
    private boolean isSub(String n){return n.toLowerCase(Locale.ROOT).matches(".*\\.(srt|ass|ssa|sub|idx|vtt|sup)$");}
    private CIFSContext guestContext(CIFSContext base){return base.withCredentials(new NtlmPasswordAuthenticator("","guest","",NtlmPasswordAuthenticator.AuthenticationType.GUEST));}
    private void connectIfNeeded() throws Exception {if(smb!=null)return;Properties p=new Properties();p.setProperty("jcifs.smb.client.minVersion","SMB202");p.setProperty("jcifs.smb.client.maxVersion","SMB311");p.setProperty("jcifs.smb.client.connTimeout","8000");p.setProperty("jcifs.smb.client.responseTimeout","12000");BaseContext base=new BaseContext(new PropertyConfiguration(p));smb=guestMode?guestContext(base):base.withCredentials(new NtlmPasswordAuthenticator(domain,user,password));}
    private void browse(String target){playingScreen=false;int token=++generation;LinearLayout l=page("共享文件");l.addView(text("正在读取…",18));io.execute(()->{try{connectIfNeeded();ArrayList<Entry> data=new ArrayList<>();try(SmbFile dir=new SmbFile(target,smb)){for(SmbFile f:dir.listFiles()){try(SmbFile item=f){String n=item.getName();boolean d=item.isDirectory();if(d||isVideo(n)||isSub(n))data.add(new Entry(n,item.getURL().toExternalForm(),d));}}}data.sort(Comparator.<Entry,Boolean>comparing(e->!e.dir).thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER));ui.post(()->{if(token!=generation)return;folder=target;entries=data;showFiles();});}catch(Exception e){ui.post(()->{if(token==generation){LinearLayout error=page("无法连接共享");error.addView(text("连接失败："+e.getClass().getSimpleName()+"。请检查共享名称和访问权限。",18));android.util.Log.w("PlayerLite","SMB browse failed",e);row(error,button("返回",()->{closeSmb();showConnect();}));}});}});}
    private void closeSmb(){CIFSContext old=smb;smb=null;if(old!=null)io.execute(()->{try{old.close();}catch(Exception ignored){}});}
    private void showFiles(){playingScreen=false;LinearLayout l=page("共享文件");l.addView(text(Uri.decode(folder),15));LinearLayout nav=new LinearLayout(this);nav.setOrientation(0);nav.addView(button("返回上级",()->{if(folder.equals(root)){closeSmb();showConnect();}else{String s=folder.endsWith("/")?folder.substring(0,folder.length()-1):folder;String parent=s.substring(0,s.lastIndexOf('/')+1);browse(parent.startsWith(root)?parent:root);}}),new LinearLayout.LayoutParams(0,dp(44),1));nav.addView(button("刷新",()->browse(folder)),new LinearLayout.LayoutParams(0,dp(44),1));l.addView(nav);ListView list=new ListView(this);ArrayList<Entry> visible=new ArrayList<>();ArrayList<String> names=new ArrayList<>();for(Entry e:entries)if(e.dir||isVideo(e.name)){visible.add(e);names.add((e.dir?"▸  ":"▶  ")+e.name);}list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,names));list.setOnItemClickListener((a,v,pos,id)->{Entry e=visible.get(pos);if(e.dir)browse(e.url);else prepare(e);});l.addView(list,new LinearLayout.LayoutParams(-1,0,1));if(!visible.isEmpty())list.requestFocus();else l.addView(text("没有视频或文件夹",16));}
    private String stem(String n){int i=n.lastIndexOf('.');return (i>0?n.substring(0,i):n).toLowerCase(Locale.ROOT);}
    private boolean match(Entry sub,Entry movie){String a=stem(sub.name),b=stem(movie.name);return a.equals(b)||a.startsWith(b+".")||a.startsWith(b+"_");}
    private File fetchSub(Entry e,File dir) throws Exception {String safe=e.name.replaceAll("[^\\p{L}\\p{N}._ -]","_");if(safe.equals(".")||safe.equals(".."))throw new IOException();File out=new File(dir,safe);try(SmbFile remote=new SmbFile(e.url,smb);InputStream in=remote.getInputStream();OutputStream dest=new FileOutputStream(out)){byte[] b=new byte[32768];int n;long total=0;while((n=in.read(b))!=-1){total+=n;if(total>32L*1024*1024)throw new IOException("subtitle too large");dest.write(b,0,n);}}catch(Exception ex){out.delete();throw ex;}return out;}
    private void prepare(Entry e){int token=++generation;ArrayList<Entry> all=new ArrayList<>(entries);LinearLayout l=page("正在打开影片…");l.addView(text(e.name,20));io.execute(()->{ArrayList<File> subs=new ArrayList<>();File dir=new File(getCacheDir(),"subs-"+token);dir.mkdirs();for(Entry s:all)if(!s.dir&&isSub(s.name)&&match(s,e)){try{File f=fetchSub(s,dir);if(!s.name.toLowerCase(Locale.ROOT).endsWith(".sub")||all.stream().noneMatch(x->x.name.equalsIgnoreCase(stem(s.name)+".idx")))subs.add(f);}catch(Exception ignored){}}ui.post(()->{if(token==generation)startVideo(e,subs);});});}
    private void startVideo(Entry e,ArrayList<File> subs){releasePlayer();video=e.url;playingScreen=true;subtitlesAdded.clear();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(Color.BLACK);VLCVideoLayout output=new VLCVideoLayout(this);frame.addView(output,new FrameLayout.LayoutParams(-1,-1));controls=new FrameLayout(this);LinearLayout bar=new LinearLayout(this);bar.setOrientation(1);bar.setPadding(dp(26),dp(12),dp(26),dp(16));bar.setBackground(bg(0xdd182330));TextView title=text(e.name,18);bar.addView(title);time=text("正在缓冲…",15);bar.addView(time);LinearLayout actions=new LinearLayout(this);String[] labels={"播放 / 暂停","−10 秒","+10 秒","字幕","音轨","外挂字幕","返回"};Runnable[] ops={()->toggle(),()->seek(-10000),()->seek(10000),()->tracks(true),()->tracks(false),()->manualSubtitle(),()->stopAndBrowse()};for(int i=0;i<labels.length;i++){Button b=button(labels[i],ops[i]);actions.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));}bar.addView(actions);controls.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));frame.addView(controls,new FrameLayout.LayoutParams(-1,-1));setContentView(frame);try{vlc=new LibVLC(this,new ArrayList<>(Arrays.asList("--network-caching=3000","--file-caching=1000","--no-video-title-show","--no-sub-autodetect-file")));player=new MediaPlayer(vlc);player.attachViews(output,null,true,false);Media m=new Media(vlc,Uri.parse(e.url));m.setHWDecoderEnabled(true,false);if(guestMode){m.addOption(":smb-user=guest");m.addOption(":smb-pwd=");}else if(!user.isEmpty()){m.addOption(":smb-user="+user);m.addOption(":smb-pwd="+password);if(!domain.isEmpty())m.addOption(":smb-domain="+domain);}player.setMedia(m);m.release();player.setEventListener(ev->{if(!playingScreen||player==null)return;if(ev.type==MediaPlayer.Event.Playing){long resume=getPreferences(0).getLong("resume:"+video,0);if(resume>0){player.setTime(resume);getPreferences(0).edit().remove("resume:"+video).apply();}for(File f:subs)if(subtitlesAdded.add(f.getAbsolutePath()))player.addSlave(IMedia.Slave.Type.Subtitle,Uri.fromFile(f),false);}else if(ev.type==MediaPlayer.Event.EncounteredError){ui.post(()->{if(playingScreen)Toast.makeText(this,"播放失败，请检查 SMB 网络或文件格式",Toast.LENGTH_LONG).show();});}});player.play();actions.getChildAt(0).requestFocus();ui.removeCallbacks(tick);ui.post(tick);}catch(Exception ex){releasePlayer();Toast.makeText(this,"播放引擎启动失败",Toast.LENGTH_LONG).show();showFiles();}}
    private String format(long ms){long s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%02d:%02d:%02d",s/3600,(s/60)%60,s%60);}
    private void toggle(){if(player!=null){if(player.isPlaying())player.pause();else player.play();}}
    private void seek(long amount){if(player!=null&&player.isSeekable())player.setTime(Math.max(0,Math.min(player.getLength(),player.getTime()+amount)));}
    private void tracks(boolean sub){if(player==null)return;MediaPlayer.TrackDescription[] tracks=sub?player.getSpuTracks():player.getAudioTracks();if(tracks==null||tracks.length==0){Toast.makeText(this,"没有可选轨道",Toast.LENGTH_SHORT).show();return;}String[] names=new String[tracks.length];int selected=-1;int current=sub?player.getSpuTrack():player.getAudioTrack();for(int i=0;i<tracks.length;i++){names[i]=tracks[i].id==-1?"关闭":tracks[i].name;if(tracks[i].id==current)selected=i;}new AlertDialog.Builder(this).setTitle(sub?"字幕轨道":"音轨").setSingleChoiceItems(names,selected,(dialog,index)->{if(player!=null){if(sub)player.setSpuTrack(tracks[index].id);else player.setAudioTrack(tracks[index].id);}dialog.dismiss();}).setNegativeButton("返回",null).show();}
    private void manualSubtitle(){ArrayList<Entry> files=new ArrayList<>();for(Entry e:entries)if(!e.dir&&isSub(e.name))files.add(e);if(files.isEmpty()){Toast.makeText(this,"当前目录没有外挂字幕",Toast.LENGTH_SHORT).show();return;}String[] names=files.stream().map(e->e.name).toArray(String[]::new);int token=generation;new AlertDialog.Builder(this).setTitle("选择 SMB 外挂字幕").setItems(names,(d,i)->io.execute(()->{try{File dir=new File(getCacheDir(),"subs-"+token);dir.mkdirs();File f=fetchSub(files.get(i),dir);ui.post(()->{if(player!=null&&playingScreen&&generation==token)player.addSlave(IMedia.Slave.Type.Subtitle,Uri.fromFile(f),true);});}catch(Exception e){ui.post(()->Toast.makeText(this,"字幕读取失败",Toast.LENGTH_SHORT).show());}})).setNegativeButton("返回",null).show();}
    private void releasePlayer(){ui.removeCallbacks(tick);if(player!=null){long t=player.getTime();if(t>0&&!video.isEmpty())getPreferences(0).edit().putLong("resume:"+video,t).apply();player.setEventListener(null);player.stop();player.detachViews();player.release();player=null;}if(vlc!=null){vlc.release();vlc=null;}getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
    private void stopAndBrowse(){playingScreen=false;generation++;releasePlayer();showFiles();}
    @Override public boolean onKeyDown(int code,KeyEvent event){if(playingScreen&&player!=null){if(code==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE){toggle();return true;}if(code==KeyEvent.KEYCODE_MEDIA_REWIND){seek(-10000);return true;}if(code==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD){seek(10000);return true;}if(controls.getVisibility()!=View.VISIBLE){if(code==KeyEvent.KEYCODE_DPAD_CENTER){toggle();return true;}if(code==KeyEvent.KEYCODE_DPAD_LEFT){seek(-10000);return true;}if(code==KeyEvent.KEYCODE_DPAD_RIGHT){seek(10000);return true;}if(code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_UP){controls.setVisibility(View.VISIBLE);controls.findFocus();return true;}}}return super.onKeyDown(code,event);}
    @Override public void onBackPressed(){if(playingScreen){if(controls.getVisibility()==View.VISIBLE){controls.setVisibility(View.GONE);return;}stopAndBrowse();}else if(!folder.isEmpty()&&smb!=null){if(folder.equals(root)){folder="";closeSmb();showConnect();}else{String s=folder.substring(0,folder.length()-(folder.endsWith("/")?1:0));browse(s.substring(0,s.lastIndexOf('/')+1));}}else super.onBackPressed();}
    @Override protected void onStop(){super.onStop();if(discovery!=null||discoveryDialog!=null){generation++;cancelDiscovery();}if(playingScreen){playingScreen=false;releasePlayer();showFiles();}}
    @Override protected void onDestroy(){generation++;cancelDiscovery();releasePlayer();closeSmb();io.shutdown();super.onDestroy();}
}
