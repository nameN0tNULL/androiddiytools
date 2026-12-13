package local.tvlite.player;

import java.util.List;
import java.util.Locale;

/** Pure directory selection and subtitle matching rules; independent of Android and SMB. */
final class DirectoryRefresh {
    private DirectoryRefresh(){}
    static int selection(List<String> urls,String preferred,int previous){
        if(urls.isEmpty())return -1;
        int found=urls.indexOf(preferred);
        return found>=0?found:Math.max(0,Math.min(previous,urls.size()-1));
    }
    static String stem(String name){
        int dot=name.lastIndexOf('.');
        return (dot>0?name.substring(0,dot):name).toLowerCase(Locale.ROOT);
    }
    static String extension(String name){
        int dot=name.lastIndexOf('.');
        return dot>=0?name.substring(dot+1).toLowerCase(Locale.ROOT):"";
    }
    static boolean matches(String subtitle,String movie){
        String a=stem(subtitle),b=stem(movie);
        return a.equals(b)||a.startsWith(b+".")||a.startsWith(b+"_");
    }
    static boolean pair(String selected,String candidate,String expectedExtension){
        return stem(selected).equals(stem(candidate))&&extension(candidate).equals(expectedExtension);
    }
}
