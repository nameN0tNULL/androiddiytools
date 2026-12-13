package local.tvlite.player;
import jcifs.CIFSContext;
import jcifs.config.PropertyConfiguration;
import jcifs.context.BaseContext;
import jcifs.smb.SmbFile;
import org.junit.Test;
import java.util.Properties;
import static org.junit.Assert.*;

public class SmbPathsTest {
    @Test public void mixedUnicodeAndReservedCharacters()throws Exception{
        String share="影视 100% + HD";
        String dir="中文 English #1";
        String name="电影 Movie 100% + #1.mkv";
        String root=SmbPaths.child("smb://127.0.0.1/",share,true);
        String folder=SmbPaths.child(root,dir,true);
        String url=SmbPaths.child(folder,name,false);
        assertTrue(url.contains("%E5"));assertTrue(url.contains("%25"));assertTrue(url.contains("%2B"));assertTrue(url.contains("%23"));
        assertEquals(name,SmbPaths.decode(url.substring(url.lastIndexOf('/')+1)));
        CIFSContext ctx=new BaseContext(new PropertyConfiguration(new Properties()));
        try(SmbFile f=SmbPaths.open(url,ctx)){
            assertEquals(share,f.getLocator().getShare());
            assertEquals("\\"+dir+"\\"+name,f.getLocator().getUNCPath());
            assertEquals(name,f.getName());
        }finally{ctx.close();}
    }
    @Test public void literalPercentEscapeNotDecodedTwice()throws Exception{
        String name="%E4%B8%AD + English.mp4";
        String url=SmbPaths.child("smb://127.0.0.1/videos/",name,false);
        CIFSContext ctx=new BaseContext(new PropertyConfiguration(new Properties()));
        try(SmbFile f=SmbPaths.open(url,ctx)){
            assertEquals("videos",f.getLocator().getShare());
            assertEquals("\\"+name,f.getLocator().getUNCPath());
        }finally{ctx.close();}
    }
    @Test(expected=IllegalArgumentException.class) public void rejectTraversal(){SmbPaths.segment("..");}
}
