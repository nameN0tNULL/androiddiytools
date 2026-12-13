package local.tvlite.home;

import android.content.Context;
import android.os.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Only this private Shizuku user service executes fixed, user-0 force-stop operations. */
public final class HibernateShell extends Binder {
    static final String DESCRIPTOR="local.tvlite.hibernate.v1";
    static final int TICK=IBinder.FIRST_CALL_TRANSACTION;
    private final int clientUid;
    private static final Pattern PKG=Pattern.compile("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+");
    private static final Pattern PACKAGE_UID=Pattern.compile("package:([^\\s]+)\\s+uid:(\\d+)");
    private static final Pattern ACTIVITY=Pattern.compile("ActivityRecord\\{[^\\n]*?\\bu0\\s+([^\\s/]+)/");
    private static final Pattern AUDIO=Pattern.compile("u/pid:(\\d+)/\\d+\\s+state:started\\b");
    private static final Pattern OWNER=Pattern.compile("OwnerUid:\\s*(\\d+)");
    private static final Pattern STATE=Pattern.compile("state=PlaybackState\\s*\\{state=[A-Z_]+\\((\\d+)\\)");
    private final Map<String,Idle> idle=new HashMap<>();
    private static final class Idle {
        long since; int seconds; boolean stopped;
        final ArrayDeque<Long> stops=new ArrayDeque<>();
        Idle(long n,int s){since=n;seconds=s;}
    }
    public HibernateShell(Context context){clientUid=context.getApplicationInfo().uid;attachInterface(null,DESCRIPTOR);}
    @Override protected synchronized boolean onTransact(int code,Parcel in,Parcel out,int flags)throws RemoteException{
        if(code==INTERFACE_TRANSACTION){out.writeString(DESCRIPTOR);return true;}
        if(code==16777115){if(Binder.getCallingUid()==clientUid||Binder.getCallingUid()==2000){System.exit(0);}return true;}
        if(code!=TICK)return super.onTransact(code,in,out,flags);
        if(android.os.Process.myUid()!=2000||Binder.getCallingUid()!=clientUid)throw new SecurityException("Shell service caller mismatch");
        in.enforceInterface(DESCRIPTOR);
        String result;
        try{result=tick(new JSONObject(in.readString()),in.readBoolean());}
        catch(Exception e){result="暂停：无法确认安全状态 ("+e.getClass().getSimpleName()+")";idle.clear();}
        out.writeNoException();out.writeString(result);return true;
    }
    static boolean excluded(String p){return p.startsWith("local.tvlite.home")||p.startsWith("com.android.")||p.startsWith("com.google.android.")||p.startsWith("moe.shizuku.")||p.equals("com.github.metacubex.clash.meta")||p.equals("android");}
    private static String command(String... args)throws Exception{
        ProcessBuilder b=new ProcessBuilder(args);b.redirectErrorStream(true);java.lang.Process p=b.start();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;
        try(InputStream in=p.getInputStream()){while((n=in.read(buffer))!=-1){if(bytes.size()+n>4*1024*1024){p.destroyForcibly();throw new IOException("oversized");}bytes.write(buffer,0,n);}}
        if(!p.waitFor(5,java.util.concurrent.TimeUnit.SECONDS)||p.exitValue()!=0){p.destroyForcibly();throw new IOException("command failed");}
        return bytes.toString("UTF-8");
    }
    private static String dump(String... names)throws Exception{
        ArrayList<String> args=new ArrayList<>(Arrays.asList("/system/bin/dumpsys","-t","4"));Collections.addAll(args,names);
        String s=command(args.toArray(new String[0]));if(s.trim().isEmpty()||s.contains("DUMP TIMEOUT")||s.contains("Permission Denial")||s.contains("Can't find service"))throw new IOException("unavailable");return s;
    }
    private static Map<String,Integer> packages(boolean third)throws Exception{
        ArrayList<String> args=new ArrayList<>(Arrays.asList("/system/bin/pm","list","packages","-U","--user","0"));if(third)Collections.addAll(args,"-3","-e");
        Map<String,Integer> m=new HashMap<>();Matcher match=PACKAGE_UID.matcher(command(args.toArray(new String[0])));while(match.find())m.put(match.group(1),Integer.parseInt(match.group(2)));
        if(m.isEmpty())throw new IOException("packages");return m;
    }
    private static final class Snapshot{
        final Set<String> foreground=new HashSet<>();
        final Set<Integer> protectedUids=new HashSet<>(),running=new HashSet<>();
        final Map<String,Integer> eligible=new HashMap<>();
    }
    private Snapshot snapshot()throws Exception{
        Snapshot s=new Snapshot();
        Map<String,Integer> all=packages(false),third=packages(true);Map<Integer,Integer> counts=new HashMap<>();
        for(int uid:all.values())counts.put(uid,counts.getOrDefault(uid,0)+1);
        for(Map.Entry<String,Integer> e:third.entrySet())if(e.getValue()>=10000&&counts.getOrDefault(e.getValue(),0)==1&&!excluded(e.getKey())&&PKG.matcher(e.getKey()).matches())s.eligible.put(e.getKey(),e.getValue());
        String user=command("/system/bin/am","get-current-user").trim();if(!user.equals("0"))throw new IOException("user");
        String activities=dump("activity","activities");String current=null;boolean top=false;
        for(String line:activities.split("\\n")){
            Matcher m=ACTIVITY.matcher(line);
            if(line.contains("topResumedActivity")||line.contains("ResumedActivity:")||line.contains("mResumedActivity")||line.contains("mFocusedApp=")){
                if(m.find()){s.foreground.add(m.group(1));if(line.contains("topResumedActivity"))top=true;}
            }else if(line.contains("* Hist")){
                current=m.find()?m.group(1):null;
            }else if(current!=null&&(line.contains("mVisible=true")||line.contains("mVisibleRequested=true")||line.contains("mClientVisible=true")))s.foreground.add(current);
        }
        if(!top)throw new IOException("foreground unknown");
        for(String p:command("/system/bin/ime","list","-a","-s").split("\\n")){int i=p.indexOf('/');if(i>0)s.foreground.add(p.substring(0,i).trim());}
        Matcher owner=OWNER.matcher(dump("connectivity"));while(owner.find())s.protectedUids.add(Integer.parseInt(owner.group(1)));
        String sessions=dump("media_session");String pkg=null;
        for(String line:sessions.split("\\n")){
            String l=line.trim();if(l.startsWith("package="))pkg=l.substring(8).trim();
            Matcher m=STATE.matcher(l);if(m.find()&&pkg!=null){int state=Integer.parseInt(m.group(1));if(state==3||state==4||state==5||state==6||state==8||state==9||state==10||state==11)s.foreground.add(pkg);}
        }
        Matcher audio=AUDIO.matcher(dump("audio"));while(audio.find())s.protectedUids.add(Integer.parseInt(audio.group(1)));
        String procs=command("/system/bin/ps","-A","-o","UID,NAME");
        for(String line:procs.split("\\n")){String[] v=line.trim().split("\\s+",2);if(v.length==2&&v[0].matches("\\d+"))s.running.add(Integer.parseInt(v[0]));}
        if(s.running.isEmpty())throw new IOException("processes");
        return s;
    }
    private boolean protectedNow(Snapshot s,String pkg,int uid){return s.foreground.contains(pkg)||s.protectedUids.contains(uid)||!Objects.equals(s.eligible.get(pkg),uid);}
    private String tick(JSONObject config,boolean manual)throws Exception{
        JSONObject rules=config.optJSONObject("rules");if(rules==null||rules.length()==0){idle.clear();return "未选择应用";}
        Snapshot s=snapshot();long now=SystemClock.elapsedRealtime();
        Set<String> touched=new HashSet<>();JSONArray events=config.optJSONArray("touched");if(events!=null)for(int i=0;i<events.length();i++)touched.add(events.optString(i));
        boolean wake=config.optBoolean("wake",true);
        ArrayList<String> report=new ArrayList<>();Set<String> keep=new HashSet<>();Iterator<String> keys=rules.keys();
        while(keys.hasNext()){
            String p=keys.next();Integer uid=s.eligible.get(p);if(uid==null)continue;keep.add(p);
            int seconds=Math.max(30,Math.min(1800,rules.optInt(p,120)));
            Idle a=idle.get(p);if(a==null||a.seconds!=seconds){a=new Idle(now,seconds);idle.put(p,a);}
            if(protectedNow(s,p,uid)||touched.contains(p)){a.since=now;a.stopped=false;a.stops.clear();continue;}
            while(!a.stops.isEmpty()&&now-a.stops.peekFirst()>600000)a.stops.removeFirst();
            if(!s.running.contains(uid))continue;
            if(!manual&&now-a.since<seconds*1000L)continue;
            if(a.stopped&&!wake&&!manual)continue;
            if(a.stops.size()>=3&&!manual){report.add(p+"：频繁复活，暂缓");continue;}
            Snapshot check=snapshot();if(protectedNow(check,p,uid)||!check.running.contains(uid)){a.since=now;continue;}
            command("/system/bin/am","force-stop","--user","0",p);
            a.stops.add(now);report.add(p+(a.stopped?"：异常复活，已再次停止":"：已休眠"));a.stopped=true;
        }
        idle.keySet().retainAll(keep);
        return report.isEmpty()?"监控中 · "+keep.size()+" 个应用":String.join("\n",report);
    }
}
