package local.tvlite.player;
import org.junit.Test;
import static org.junit.Assert.*;
public class SeekTimeTest {
 @Test public void carriesAcrossUnits(){SeekTime s=new SeekTime(7200000,3599000);s.adjust(2,1);assertEquals(1,s.part(0));assertEquals(0,s.part(1));assertEquals(0,s.part(2));assertEquals(3600000,s.millis());}
 @Test public void clampsAtEnds(){SeekTime s=new SeekTime(3600500,0);s.adjust(2,-1);assertEquals(0,s.millis());s.adjust(0,5);assertEquals(3600000,s.millis());}
 @Test public void excludesExactEnd(){SeekTime s=new SeekTime(60000,60000);assertEquals(59000,s.millis());}
 @Test public void longMovie(){SeekTime s=new SeekTime(30*3600000L,25*3600000L+62000);assertEquals(25,s.part(0));assertEquals(1,s.part(1));assertEquals(2,s.part(2));}
}
