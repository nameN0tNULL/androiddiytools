package local.tvlite.files;

import android.app.*;
import android.os.*;
import android.os.Handler;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import jcifs.CIFSContext;
import jcifs.config.PropertyConfiguration;
import jcifs.context.BaseContext;
import jcifs.smb.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private ExecutorService io;
    private volatile int generation=0;
    private volatile boolean active=false,busy=false;
    private final ThreadLocal<Integer> taskToken=new ThreadLocal<>();
    private String localRoot,localPath,remotePath="",host="",user="",pass="";
    private boolean guest=true,remote=false,shares=false;
    private Node clipboard;
    private boolean cut;
    private TextView status;
    private final ArrayList<Node> nodes=new ArrayList<>();
    private static final class Node {
        final String name,path; final boolean remote,dir,share;
        Node(String n,String p,boolean r,boolean d,boolean s){name=n;path=p;remote=r;dir=d;share=s;}
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int c){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(12));return d;}
    private TextView text(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(0xffedf4ff);return t;}
    private Button button(String s,Runnable run){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(16);b.setTextColor(Color.WHITE);b.setBackground(bg(0xff293c53));b.setOnFocusChangeListener((v,f)->{GradientDrawable d=bg(f?0xff526e95:0xff293c53);if(f)d.setStroke(dp(2),0xffeaf2ff);b.setBackground(d);});b.setOnClickListener(v->{if(!busy)run.run();});return b;}
    private LinearLayout page(String name){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(32),dp(18),dp(32),dp(18));l.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff435a77,0xff101824}));TextView h=text(name,28);h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);l.addView(h);setContentView(l);return l;}
    private void row(LinearLayout l,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.setMargins(0,dp(4),0,dp(4));l.addView(v,p);}
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().getDecorView().setSystemUiVisibility(5894);try{localRoot=Environment.getExternalStorageDirectory().getCanonicalPath();}catch(IOException ex){localRoot=Environment.getExternalStorageDirectory().getAbsolutePath();}localPath=localRoot;host=getPreferences(0).getString("host","");guest=getPreferences(0).getBoolean("guest",true);user=getPreferences(0).getString("user","");}
    @Override protected void onStart(){super.onStart();active=true;io=Executors.newSingleThreadExecutor();show();}
    @Override protected void onStop(){active=false;generation++;busy=false;if(io!=null)io.shutdownNow();io=null;super.onStop();}
    private boolean storage(){return Build.VERSION.SDK_INT<30||Environment.isExternalStorageManager();}
    private String current(){return remote?remotePath:localPath;}
    private interface Work<T>{T run()throws Exception;}
    private interface Done<T>{void done(T v);}
    private <T> void run(Work<T> w,Done<T> d){if(!active||busy||io==null)return;busy=true;int token=++generation;if(status!=null)status.setText("正在处理…");io.execute(()->{taskToken.set(token);try{check();T result=w.run();ui.post(()->{if(active&&generation==token){busy=false;d.done(result);}});}catch(Exception e){ui.post(()->{if(active&&generation==token){busy=false;if(status!=null)status.setText("操作失败："+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));}});}finally{taskToken.remove();}});}
    private void check()throws IOException{if(!active||Thread.currentThread().isInterrupted()||!Objects.equals(taskToken.get(),generation))throw new IOException("已取消");}
    private CIFSContext context()throws Exception{Properties p=new Properties();p.setProperty("jcifs.smb.client.minVersion","SMB202");p.setProperty("jcifs.smb.client.maxVersion","SMB311");p.setProperty("jcifs.smb.client.connTimeout","4000");p.setProperty("jcifs.smb.client.responseTimeout","7000");if(guest)p.setProperty("jcifs.smb.client.ipcSigningEnforced","false");CIFSContext c=new BaseContext(new PropertyConfiguration(p));return guest?c.withCredentials(new NtlmPasswordAuthenticator("","guest","",NtlmPasswordAuthenticator.AuthenticationType.GUEST)):c.withCredentials(new NtlmPasswordAuthenticator("",user,pass));}
    private File local(String p)throws IOException{File raw=new File(p).getAbsoluteFile(),f=raw.getCanonicalFile();if(!raw.equals(f)||!FileOps.inside(new File(localRoot),f))throw new IOException("超出共享存储范围");return f;}
    private String child(String parent,String name,boolean r,boolean dir){if(name.isEmpty()||name.equals(".")||name.equals("..")||name.contains("/")||name.contains("\\"))throw new IllegalArgumentException("文件名无效");return r?SmbPaths.child(parent,name,dir):new File(parent,name).getPath();}
    private void show(){
        LinearLayout l=page("文件管理");
        LinearLayout nav=new LinearLayout(this);String[] names={"本机","SMB","返回上级","刷新","新建目录","粘贴","安装权限"};Runnable[] actions={()->{remote=false;show();},()->{remote=true;if(remotePath.isEmpty())connect();else show();},()->up(),()->show(),()->newFolder(),()->paste(),()->unknownSources()};
        for(int i=0;i<names.length;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(46),1);lp.setMargins(dp(3),0,dp(3),0);nav.addView(button(names[i],actions[i]),lp);}l.addView(nav);
        TextView path=text(remote?(remotePath.isEmpty()?"网络共享":Uri.decode(remotePath)):localPath,15);l.addView(path);
        status=text(clipboard==null?"长按 OK 管理文件":"待"+(cut?"移动":"复制")+"："+clipboard.name,14);l.addView(status);
        if(!remote&&!storage()){row(l,button("允许访问本机共享存储",()->{try{startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName())));}catch(Exception e){startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));}}));return;}
        if(remote&&remotePath.isEmpty()){row(l,button("连接 SMB",()->connect()));return;}
        ListView list=new ListView(this);list.setDivider(null);list.setDividerHeight(dp(4));list.setSelector(bg(0xff466388));l.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        final boolean r=remote;final String p=current();final boolean s=shares&&remote;
        run(()->listing(p,r,s),result->{nodes.clear();nodes.addAll(result);ArrayList<String> labels=new ArrayList<>();for(Node n:result)labels.add((n.dir?"▰  ":"     ")+n.name);list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,labels){@Override public View getView(int i,View v,android.view.ViewGroup parent){TextView t=(TextView)super.getView(i,v,parent);t.setTextColor(Color.WHITE);t.setTextSize(18);t.setPadding(dp(16),dp(9),dp(16),dp(9));return t;}});list.setOnItemClickListener((a,v,i,id)->{Node n=nodes.get(i);if(n.dir){if(n.remote){remotePath=n.path;shares=false;}else localPath=n.path;show();}else actions(n);});list.setOnItemLongClickListener((a,v,i,id)->{actions(nodes.get(i));return true;});status.setText(result.size()+" 项 · 长按 OK 管理"+(clipboard==null?"":" · 待处理："+clipboard.name));if(!result.isEmpty())list.requestFocus();});
    }
    private ArrayList<Node> listing(String p,boolean r,boolean s)throws Exception{ArrayList<Node> out=new ArrayList<>();if(r){CIFSContext c=context();try(SmbFile f=SmbPaths.open(p,c)){for(SmbFile x:f.listFiles()){try(SmbFile item=x){check();String n=item.getName();boolean dir=s||item.isDirectory();if(n.endsWith("/"))n=n.substring(0,n.length()-1);if(s&&(item.getType()!=jcifs.SmbConstants.TYPE_SHARE||n.endsWith("$")))continue;out.add(new Node(n,child(p,n,true,dir),true,dir,s));}}}finally{c.close();}}else{File[] a=local(p).listFiles();if(a==null)throw new IOException("无法读取目录");for(File f:a){check();if(f.getAbsoluteFile().equals(f.getCanonicalFile())&&FileOps.inside(new File(localRoot),f))out.add(new Node(f.getName(),f.getPath(),false,f.isDirectory(),false));}}
        out.sort((a,b)->a.dir!=b.dir?(a.dir?-1:1):FileOps.compareNames(a.name,b.name));return out;}
    private void connect(){LinearLayout l=page("连接 SMB");EditText h=field(l,"IP 地址",host,false);CheckBox g=new CheckBox(this);g.setText("匿名访问");g.setChecked(guest);l.addView(g);EditText u=field(l,"用户名",user,false),pw=field(l,"密码（仅本次会话）",pass,true);u.setVisibility(guest?View.GONE:View.VISIBLE);pw.setVisibility(guest?View.GONE:View.VISIBLE);g.setOnCheckedChangeListener((v,on)->{u.setVisibility(on?View.GONE:View.VISIBLE);pw.setVisibility(on?View.GONE:View.VISIBLE);});status=text("",14);l.addView(status);
        row(l,button("连接",()->{String address=h.getText().toString().trim();if(!address.matches("[A-Za-z0-9][A-Za-z0-9.-]*")||address.endsWith(".")){status.setText("请输入有效 IP 或主机名");return;}if(!g.isChecked()&&u.getText().toString().trim().isEmpty()){status.setText("请输入用户名");return;}clipboard=null;host=address;guest=g.isChecked();user=guest?"":u.getText().toString();pass=guest?"":pw.getText().toString();getPreferences(0).edit().putString("host",host).putBoolean("guest",guest).putString("user",user).apply();remote=true;shares=true;remotePath="smb://"+host+"/";show();}));row(l,button("返回",()->{remote=false;show();}));}
    private EditText field(LinearLayout l,String hint,String value,boolean secret){EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);if(secret)e.setInputType(129);e.setText(value);row(l,e);return e;}
    private void up(){if(remote){String base="smb://"+host+"/";if(remotePath.equals(base)||remotePath.isEmpty()){remote=false;show();return;}String s=remotePath.substring(0,remotePath.length()-(remotePath.endsWith("/")?1:0));remotePath=s.substring(0,s.lastIndexOf('/')+1);shares=remotePath.equals(base);}else{if(localPath.equals(localRoot)){finish();return;}localPath=new File(localPath).getParent();}show();}
    private void actions(Node n){if(n.share)return;String[] options=n.dir?(n.remote?new String[]{"重命名"}:new String[]{"重命名","删除空目录"}):(isApk(n)?new String[]{"安装 APK","复制","移动","重命名","删除"}:new String[]{"复制","移动","重命名","删除"});new AlertDialog.Builder(this).setTitle(n.name).setItems(options,(d,i)->{String op=options[i];if(op.equals("安装 APK")){installApk(n);return;}if(op.equals("复制")||op.equals("移动")){clipboard=n;cut=op.equals("移动");status.setText("请选择目标目录，再按粘贴");}else if(op.equals("重命名"))askName("重命名",n.name,name->rename(n,name));else confirm("删除 "+n.name+"？","只删除所选文件或空目录，不可撤销。",()->run(()->{delete(n);return true;},v->show()));}).setNegativeButton("返回",null).show();}
    private boolean isApk(Node n){return !n.dir&&n.name.toLowerCase(Locale.ROOT).endsWith(".apk");}
    private void unknownSources(){
        boolean allowed=getPackageManager().canRequestPackageInstalls();
        new AlertDialog.Builder(this).setTitle("安装未知应用").setMessage(allowed?"Files Lite 已获准请求安装 APK。每次安装仍需在 Android 系统界面确认。":"如需安装本机或 SMB 中的 APK，请在系统设置中允许 Files Lite 安装未知应用。仅授权此文件管理器，不影响其他应用。")
          .setPositiveButton("打开系统设置",(d,w)->{try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}catch(ActivityNotFoundException ex){Toast.makeText(this,"设备未提供未知应用安装设置",Toast.LENGTH_LONG).show();}})
          .setNegativeButton("返回",null).show();
    }
    private void installApk(Node n){
        if(!isApk(n)||busy)return;
        if(!getPackageManager().canRequestPackageInstalls()){unknownSources();return;}
        confirm("安装 "+n.name+"？",n.remote?"从 SMB 读取 APK 到本机临时缓存，再打开 Android 安装界面。仅安装可信来源的 APK。":"使用 Android 系统安装界面确认安装。仅安装可信来源的 APK。",()->run(()->stageApk(n),file->{
            if(!getPackageManager().canRequestPackageInstalls()){file.delete();unknownSources();return;}
            Uri uri=ApkProvider.uri(this,file);
            Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,ApkProvider.MIME).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("APK",uri));
            android.content.pm.ResolveInfo resolved=getPackageManager().resolveActivity(intent,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            if(resolved==null||resolved.activityInfo==null||(resolved.activityInfo.applicationInfo.flags&(android.content.pm.ApplicationInfo.FLAG_SYSTEM|android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))==0){file.delete();status.setText("未找到可信的系统 APK 安装器");return;}
            intent.setComponent(new ComponentName(resolved.activityInfo.packageName,resolved.activityInfo.name));
            try{startActivity(intent);status.setText("请在系统安装界面确认");}catch(Exception e){file.delete();status.setText("无法打开系统安装器："+e.getClass().getSimpleName());}
        }));
    }
    private File stageApk(Node n)throws Exception{
        File dir=ApkProvider.directory(this);if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法创建安装缓存");
        File[] stale=dir.listFiles();if(stale!=null)for(File f:stale)if(f.isFile()&&f.getName().matches("apk-[A-Za-z0-9_-]+\\.apk")&&System.currentTimeMillis()-f.lastModified()>24*3600*1000L)f.delete();
        long limit=Math.min(512L*1024*1024,Math.max(0,dir.getUsableSpace()-64L*1024*1024));
        File target=File.createTempFile("apk-",".apk",dir);boolean success=false;
        try{
            if(n.remote){CIFSContext c=context();try(SmbFile a=SmbPaths.open(n.path,c)){if(a.isDirectory())throw new IOException("不是 APK 文件");long size=a.length();if(size<=0||size>limit)throw new IOException("APK 过大或空间不足");try(InputStream in=a.getInputStream()){copyApk(in,target,size,limit);}}finally{c.close();}}
            else{File src=local(n.path);long size=src.length();if(!src.isFile()||size<=0||size>limit)throw new IOException("APK 无效、过大或空间不足");try(InputStream in=new FileInputStream(src)){copyApk(in,target,size,limit);}}
            check();if(getPackageManager().getPackageArchiveInfo(target.getAbsolutePath(),0)==null)throw new IOException("无法识别 APK，暂不支持拆分安装包");
            success=true;return target;
        }finally{if(!success)target.delete();}
    }
    private void copyApk(InputStream in,File dst,long expected,long limit)throws IOException{
        try(FileOutputStream out=new FileOutputStream(dst)){byte[] b=new byte[131072];long total=0;int count;while((count=in.read(b))!=-1){check();total+=count;if(total>limit||total>expected)throw new IOException("APK 大小发生变化或空间不足");out.write(b,0,count);}if(total!=expected)throw new IOException("APK 读取不完整");out.getFD().sync();}
    }
    private void confirm(String title,String msg,Runnable op){new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("确认",(d,w)->op.run()).setNegativeButton("取消",null).show();}
    private void askName(String title,String val,Done<String> action){EditText e=new EditText(this);e.setSingleLine(true);e.setText(val);new AlertDialog.Builder(this).setTitle(title).setView(e).setPositiveButton("确定",(d,w)->{String n=e.getText().toString();if(n.isEmpty()||n.equals(".")||n.equals("..")||n.contains("/")||n.contains("\\")){status.setText("文件名无效");return;}action.done(n);}).setNegativeButton("取消",null).show();}
    private void newFolder(){if(remote&&(shares||remotePath.isEmpty()))return;final boolean r=remote;final String p=current();askName("新建文件夹","",name->run(()->{String dst=child(p,name,r,true);if(r){CIFSContext c=context();try(SmbFile f=SmbPaths.open(dst,c)){if(f.exists())throw new IOException("目标已存在");check();f.mkdir();}finally{c.close();}}else if(!local(dst).mkdir())throw new IOException("无法创建目录");return true;},v->show()));}
    private void rename(Node n,String name){String p=current();run(()->{String dst=child(p,name,n.remote,n.dir);if(n.remote){CIFSContext c=context();try(SmbFile a=SmbPaths.open(n.path,c);SmbFile b=SmbPaths.open(dst,c)){if(b.exists())throw new IOException("目标已存在");check();a.renameTo(b);}finally{c.close();}}else{File a=local(n.path),b=local(dst);if(b.exists()||!a.renameTo(b))throw new IOException("无法重命名");}return true;},v->show());}
    private void delete(Node n)throws Exception{check();if(n.remote){CIFSContext c=context();try(SmbFile a=SmbPaths.open(n.path,c)){if(n.dir)throw new IOException("暂不支持删除 SMB 目录");check();a.delete();}finally{c.close();}}else{File f=local(n.path);if(!f.delete())throw new IOException("删除失败或目录非空");}}
    private void paste(){Node n=clipboard;if(n==null||remote&&(shares||remotePath.isEmpty()))return;final String parent=current();final boolean r=remote,moving=cut;confirm((moving?"移动 ":"复制 ")+n.name,"目标："+Uri.decode(parent)+"\n不覆盖已有文件。",()->run(()->{copy(n,parent,r);if(moving){check();delete(n);}return true;},v->{clipboard=null;show();}));}
    private void copy(Node n,String parent,boolean r)throws Exception{
        String dst=child(parent,n.name,r,false),temp=child(parent,".tvlite-"+UUID.randomUUID()+".part",r,false);
        CIFSContext c=n.remote||r?context():null;boolean created=false,committed=false;
        SmbFile src=null,part=null,target=null;
        try{
            if(n.remote)src=SmbPaths.open(n.path,c);
            if(r){part=SmbPaths.open(temp,c);target=SmbPaths.open(dst,c);if(target.exists())throw new IOException("目标已存在");part.createNewFile();created=true;}
            else{if(local(dst).exists())throw new IOException("目标已存在");if(!local(temp).createNewFile())throw new IOException("无法创建临时文件");created=true;}
            try(InputStream in=n.remote?src.getInputStream():new FileInputStream(local(n.path));OutputStream out=r?part.getOutputStream():new FileOutputStream(local(temp))){byte[] b=new byte[131072];int k;while((k=in.read(b))!=-1){check();out.write(b,0,k);}out.flush();}
            check();if(r){if(target.exists())throw new IOException("目标已存在");check();part.renameTo(target);}else{java.nio.file.Files.move(local(temp).toPath(),local(dst).toPath());}committed=true;
        }finally{if(created&&!committed)try{if(r)part.delete();else local(temp).delete();}catch(Exception ignored){}if(src!=null)src.close();if(part!=null)part.close();if(target!=null)target.close();if(c!=null)c.close();}
    }
    @Override public void onBackPressed(){if(busy){generation++;busy=false;if(io!=null)io.shutdownNow();io=Executors.newSingleThreadExecutor();show();return;}up();}
}
