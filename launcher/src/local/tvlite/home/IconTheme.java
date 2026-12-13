package local.tvlite.home;

import java.util.Locale;

/** Local, deterministic card palettes. No remote artwork or dependencies. */
final class IconTheme {
    static final int AUTO=0, ORIGINAL=1, BANNER=2, SYMBOL=3;
    static final int WIDTH=480, HEIGHT=288;
    enum Brand { YOUTUBE, BILIBILI, PLAYER, CINEMA, FILES, LIVE, MORE, OTHER }
    final Brand brand;
    final int top,bottom,ink;
    private IconTheme(Brand brand,int top,int bottom,int ink){
        this.brand=brand;this.top=top;this.bottom=bottom;this.ink=ink;
    }
    static IconTheme forPackage(String pkg){
        switch(pkg){
            case "org.smarttube.stable":
            case "com.google.android.youtube.tv": return new IconTheme(Brand.YOUTUBE,0xfffdfdfd,0xffe7eaf0,0xffff0033);
            case "com.xiaodianshi.tv.yst": return new IconTheme(Brand.BILIBILI,0xff06b9e8,0xff008bbd,0xffffffff);
            case "local.tvlite.player": return new IconTheme(Brand.PLAYER,0xff63caff,0xff2254b9,0xffffffff);
            case "com.webtv.cinema.chromecast.lite":
            case "com.webtv.cinema.chromecast.full": return new IconTheme(Brand.CINEMA,0xff4e365e,0xff191423,0xffefd099);
            case "local.tvlite.files": return new IconTheme(Brand.FILES,0xff447ab8,0xff25446f,0xffe4f2ff);
            case "com.example.iptvplayer":
            case "cw.mer.lintv": return new IconTheme(Brand.LIVE,0xff268778,0xff124b49,0xffeafffa);
            case "__more": return new IconTheme(Brand.MORE,0xff50627a,0xff2d394d,0xffeaf0f8);
            default: return new IconTheme(Brand.OTHER,0xff4a617c,0xff25354a,0xfff2f5fa);
        }
    }
    static int mode(int value){return value>=AUTO&&value<=SYMBOL?value:AUTO;}
    static boolean usableBanner(int w,int h){
        return w>=240&&h>=120&&w*1.0/h>=1.45&&w*1.0/h<=2.1;
    }
    static String cacheKey(String pkg,long updated,int mode,boolean original,long customStamp){
        return pkg+"|"+updated+"|"+mode(mode)+"|"+original+"|"+customStamp;
    }
    static String monogram(String label){
        String clean=label==null?"":label.trim();
        if(clean.isEmpty())return "?";
        return new String(Character.toChars(clean.codePointAt(0))).toUpperCase(Locale.ROOT);
    }
}
