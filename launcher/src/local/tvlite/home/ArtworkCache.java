package local.tvlite.home;

import android.graphics.Bitmap;
import android.util.LruCache;

/** Bounded, memory-only thumbnails. Never recycle a bitmap still used by a View. */
final class ArtworkCache {
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(8*1024*1024){
        @Override protected int sizeOf(String key,Bitmap value){return value.getAllocationByteCount();}
    };
    Bitmap get(String key){return cache.get(key);}
    void put(String key,Bitmap bitmap){cache.put(key,bitmap);}
    void clear(){cache.evictAll();}
}
