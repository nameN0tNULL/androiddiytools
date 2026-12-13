package local.tvlite.home;
import org.junit.Test;
import static org.junit.Assert.*;

public class IconThemeTest {
    @Test public void exactCardAspect(){assertEquals(5*IconTheme.HEIGHT,3*IconTheme.WIDTH);}
    @Test public void knownPackages(){
        assertEquals(IconTheme.Brand.PLAYER,IconTheme.forPackage("local.tvlite.player").brand);
        assertEquals(IconTheme.Brand.CINEMA,IconTheme.forPackage("com.webtv.cinema.chromecast.lite").brand);
        assertEquals(IconTheme.Brand.OTHER,IconTheme.forPackage("example.unknown").brand);
    }
    @Test public void rejectsSquareTinyAndExtremeBanner(){
        assertTrue(IconTheme.usableBanner(320,180));
        assertFalse(IconTheme.usableBanner(96,96));
        assertFalse(IconTheme.usableBanner(200,120));
        assertFalse(IconTheme.usableBanner(1000,100));
    }
    @Test public void cacheSeparatesPackageUpdateAndPreference(){
        String base=IconTheme.cacheKey("app",1,0,false,0);
        assertNotEquals(base,IconTheme.cacheKey("app",2,0,false,0));
        assertNotEquals(base,IconTheme.cacheKey("app",1,1,false,0));
        assertNotEquals(base,IconTheme.cacheKey("app",1,0,true,0));
        assertNotEquals(base,IconTheme.cacheKey("app",1,0,false,2));
    }
    @Test public void unicodeMonogramAndMode(){
        assertEquals("影",IconTheme.monogram("  影音"));
        assertEquals("A",IconTheme.monogram("app"));
        assertEquals("?",IconTheme.monogram(""));
        assertEquals(IconTheme.AUTO,IconTheme.mode(-1));
    }
}
