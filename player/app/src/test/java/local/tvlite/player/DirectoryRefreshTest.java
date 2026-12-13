package local.tvlite.player;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class DirectoryRefreshTest {
    @Test public void focusFollowsPathAfterInsert(){
        assertEquals(2,DirectoryRefresh.selection(Arrays.asList("a","b","c"),"c",1));
    }
    @Test public void removedSelectionClampsAndEmptyReturnsMinusOne(){
        assertEquals(1,DirectoryRefresh.selection(Arrays.asList("a","b"),"gone",7));
        assertEquals(0,DirectoryRefresh.selection(Arrays.asList("a","b"),"gone",-1));
        assertEquals(-1,DirectoryRefresh.selection(Collections.emptyList(),"gone",0));
    }
    @Test public void languageSuffixAndCase(){
        assertTrue(DirectoryRefresh.matches("电影.zh-Hans.SRT","电影.mkv"));
        assertTrue(DirectoryRefresh.matches("Movie_en.ass","MOVIE.mp4"));
        assertFalse(DirectoryRefresh.matches("Movie2.srt","Movie.mp4"));
    }
    @Test public void bitmapPairRequiresSameStemAndExtension(){
        assertTrue(DirectoryRefresh.pair("电影.IDX","电影.Sub","sub"));
        assertFalse(DirectoryRefresh.pair("电影.idx","电影.en.sub","sub"));
        assertFalse(DirectoryRefresh.pair("电影.idx","电影.srt","sub"));
    }
}
