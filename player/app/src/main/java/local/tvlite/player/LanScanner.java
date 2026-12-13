package local.tvlite.player;

import android.content.Context;
import android.net.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** User-initiated, bounded TCP discovery on the local physical IPv4 link only. */
final class LanScanner {
    private LanScanner(){}
    private static long ipv4(Inet4Address a){
        long n=0;for(byte b:a.getAddress())n=(n<<8)|(b&255);return n;
    }
    private static String address(long v){
        return ((v>>>24)&255)+"."+((v>>>16)&255)+"."+((v>>>8)&255)+"."+(v&255);
    }
    static List<String> scan(Context context) throws Exception {
        ConnectivityManager cm=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network active=cm.getActiveNetwork(),chosen=null;
        LinkAddress link=null;
        ArrayList<Network> networks=new ArrayList<>();
        if(active!=null)networks.add(active);
        for(Network n:cm.getAllNetworks())if(!networks.contains(n))networks.add(n);
        for(Network n:networks){
            NetworkCapabilities caps=cm.getNetworkCapabilities(n);
            if(caps==null||caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)||
               !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)||caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)))continue;
            LinkProperties lp=cm.getLinkProperties(n);if(lp==null)continue;
            for(LinkAddress a:lp.getLinkAddresses()){
                if(a.getAddress() instanceof Inet4Address && a.getAddress().isSiteLocalAddress() && a.getPrefixLength()>0 && a.getPrefixLength()<=30){chosen=n;link=a;break;}
            }
            if(link!=null)break;
        }
        if(link==null)throw new IllegalStateException("No local private IPv4 link");
        final Network network=chosen;
        int prefix=Math.max(24,link.getPrefixLength()); // never scan over 254 hosts
        long own=ipv4((Inet4Address)link.getAddress());
        long mask=(0xffffffffL<<(32-prefix))&0xffffffffL;
        long start=own&mask,end=start|(~mask&0xffffffffL);
        ExecutorService pool=Executors.newFixedThreadPool(12);
        ArrayList<Future<Long>> tasks=new ArrayList<>();
        try{
            for(long i=start+1;i<end;i++){
                if(i==own)continue;
                final long candidate=i;
                tasks.add(pool.submit(()->{
                    try(Socket socket=network.getSocketFactory().createSocket()){
                        socket.connect(new InetSocketAddress(address(candidate),445),1500);
                        return candidate;
                    }catch(Exception ignored){return -1L;}
                }));
            }
            ArrayList<Long> hits=new ArrayList<>();
            for(Future<Long> f:tasks){if(Thread.currentThread().isInterrupted())throw new InterruptedException();long v=f.get();if(v>=0)hits.add(v);}
            Collections.sort(hits);ArrayList<String> results=new ArrayList<>();for(long v:hits)results.add(address(v));return results;
        }finally{pool.shutdownNow();}
    }
}
