package local.tvlite.files;
import java.io.File;
import java.io.IOException;
/** Trimmed from WishiFiles FileOps.java (GPL-3.0), see README and LICENSE. */
final class FileOps {
    static int compareNames(String a,String b){return a.compareToIgnoreCase(b);}
    static boolean inside(File parent,File child){
        try {
            String p=parent.getCanonicalPath()+File.separator,c=child.getCanonicalPath()+File.separator;
            return c.startsWith(p);
        } catch(IOException e){return false;}
    }
}
