package local.tvlite.home;

import android.content.ContentResolver;
import android.graphics.*;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;

/** Decode a user-selected document to a bounded, private thumbnail. */
final class ArtworkImport {
    private ArtworkImport(){}
    static void save(ContentResolver resolver,Uri uri,File target)throws IOException{
        BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
        try(InputStream in=resolver.openInputStream(uri)){if(in==null)throw new IOException("No image");BitmapFactory.decodeStream(in,null,options);}
        if(options.outWidth<=0||options.outHeight<=0||options.outWidth>30000||options.outHeight>30000)throw new IOException("Invalid image size");
        int sample=1;
        while(Math.max(options.outWidth,options.outHeight)/sample>1600)sample*=2;
        options.inJustDecodeBounds=false;options.inSampleSize=sample;
        Bitmap source;
        try(InputStream in=resolver.openInputStream(uri)){if(in==null)throw new IOException("No image");source=BitmapFactory.decodeStream(in,null,options);}
        if(source==null)throw new IOException("Invalid image");
        Bitmap result=null;
        try{
            result=Bitmap.createBitmap(IconTheme.WIDTH,IconTheme.HEIGHT,Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(result);canvas.drawColor(0xff26354a);
            AppArtwork.drawCrop(canvas,new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG),source);
            File parent=target.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Cannot create artwork directory");
            AtomicFile file=new AtomicFile(target);FileOutputStream out=null;
            try{out=file.startWrite();if(!result.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Cannot save image");file.finishWrite(out);}
            catch(IOException|RuntimeException e){if(out!=null)file.failWrite(out);throw e;}
        }finally{source.recycle();if(result!=null)result.recycle();}
    }
}
