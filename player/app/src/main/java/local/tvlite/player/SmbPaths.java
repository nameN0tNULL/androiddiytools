package local.tvlite.player;

import jcifs.CIFSContext;
import jcifs.smb.SmbFile;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Persist escaped UTF-8 paths; resolve raw SMB names through the parent resource. */
final class SmbPaths {
    private SmbPaths(){}
    static String segment(String raw){
        if(raw==null||raw.isEmpty()||raw.equals(".")||raw.equals("..")||raw.indexOf('/')>=0||raw.indexOf('\\')>=0||raw.indexOf('\0')>=0)
            throw new IllegalArgumentException("Invalid SMB path segment");
        try{return URLEncoder.encode(raw,"UTF-8").replace("+","%20").replace("%7E","~");}
        catch(java.io.UnsupportedEncodingException impossible){throw new AssertionError(impossible);}
    }
    static String child(String parent,String name,boolean directory){
        if(!parent.endsWith("/"))throw new IllegalArgumentException("Parent is not directory");
        if(directory&&name.endsWith("/"))name=name.substring(0,name.length()-1);
        return parent+segment(name)+(directory?"/":"");
    }
    static String decode(String encoded){
        try{return URLDecoder.decode(encoded.replace("+","%2B"),"UTF-8");}
        catch(java.io.UnsupportedEncodingException impossible){throw new AssertionError(impossible);}
    }
    static SmbFile open(String escaped,CIFSContext context)throws Exception{
        URI uri=new URI(escaped);
        if(!"smb".equals(uri.getScheme())||uri.getHost()==null||uri.getRawUserInfo()!=null||uri.getRawQuery()!=null||uri.getRawFragment()!=null)
            throw new IllegalArgumentException("Invalid SMB URI");
        String path=uri.getRawPath();
        SmbFile current=new SmbFile("smb://"+uri.getRawAuthority()+"/",context);
        if(path==null||path.equals("/")||path.isEmpty())return current;
        try{
            String[] parts=path.substring(1).split("/",-1);
            for(int i=0;i<parts.length;i++){
                if(i==parts.length-1&&parts[i].isEmpty())break;
                String raw=decode(parts[i]);
                segment(raw); // reject traversal and separators even when encoded
                SmbFile next=new SmbFile(current,raw+(i<parts.length-1?"/":""));
                current.close();current=next;
            }
            return current;
        }catch(Exception e){current.close();throw e;}
    }
}
