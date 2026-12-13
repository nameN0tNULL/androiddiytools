package local.tvlite.home;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import java.io.File;

/** Draw one 5:3 card, without a second icon container or online image fetch. */
final class AppArtwork {
    private static final int W=IconTheme.WIDTH,H=IconTheme.HEIGHT;
    private final ArtworkCache cache=new ArtworkCache();
    private final File directory;
    AppArtwork(Context context){directory=new File(context.getFilesDir(),"artwork");}
    File customFile(String pkg){return new File(directory,pkg+".png");}
    void clear(){cache.clear();}
    Bitmap get(String pkg,String label,Drawable icon,Drawable banner,long updated,int mode,boolean original){
        File custom=customFile(pkg);
        boolean useCustom=!original&&mode==IconTheme.AUTO&&custom.isFile();
        String key=IconTheme.cacheKey(pkg,updated,mode,original,useCustom?custom.lastModified():0);
        Bitmap found=cache.get(key);if(found!=null)return found;
        Bitmap result=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(result);
        IconTheme theme=IconTheme.forPackage(pkg);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        background(c,p,theme.top,theme.bottom);
        boolean drawn=false;
        if(useCustom){
            try{Bitmap image=BitmapFactory.decodeFile(custom.getPath());if(image!=null){drawCrop(c,p,image);image.recycle();drawn=true;}}catch(RuntimeException ignored){}
        }
        if(!drawn){
            int choice=original?IconTheme.ORIGINAL:IconTheme.mode(mode);
            if(choice==IconTheme.AUTO&&theme.brand!=IconTheme.Brand.OTHER){
                brand(c,p,theme,label);drawn=true;
            }else if((choice==IconTheme.AUTO||choice==IconTheme.BANNER)&&banner!=null&&IconTheme.usableBanner(banner.getIntrinsicWidth(),banner.getIntrinsicHeight())){
                // Fit rather than crop: keep all text in the original TV banner.
                drawFit(c,banner,new RectF(0,0,W,H));drawn=true;
            }else if(choice==IconTheme.SYMBOL){
                if(theme.brand!=IconTheme.Brand.OTHER)brand(c,p,theme,label);else monogram(c,p,theme,label);
                drawn=true;
            }
            if(!drawn){
                if(icon==null){monogram(c,p,theme,label);}
                else if(choice!=IconTheme.ORIGINAL&&icon instanceof AdaptiveIconDrawable){
                    AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)icon;
                    int color=sample(adaptive.getBackground(),theme.top);
                    background(c,p,mix(color,0xffffffff,.10f),mix(color,0xff142033,.36f));
                    Drawable front=adaptive.getForeground();
                    if(front!=null){c.save();c.clipRect(124,36,356,252);drawFit(c,front,new RectF(94,0,386,288));c.restore();}
                    else drawFit(c,icon,new RectF(156,60,324,228));
                }else{
                    if(choice!=IconTheme.ORIGINAL){
                        int color=sample(icon,theme.top);
                        background(c,p,mix(color,0xff29384c,.48f),mix(color,0xff141c2b,.72f));
                    }
                    drawFit(c,icon,new RectF(152,56,328,232));
                }
            }
        }
        cache.put(key,result);return result;
    }
    private static void background(Canvas c,Paint p,int a,int b){
        p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,W,H,a,b,Shader.TileMode.CLAMP));
        c.drawRect(0,0,W,H,p);p.setShader(null);
    }
    private static int mix(int a,int b,float f){
        return Color.rgb(Math.round(Color.red(a)*(1-f)+Color.red(b)*f),Math.round(Color.green(a)*(1-f)+Color.green(b)*f),Math.round(Color.blue(a)*(1-f)+Color.blue(b)*f));
    }
    private static int sample(Drawable drawable,int fallback){
        if(drawable==null)return fallback;
        Bitmap b=Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888);
        try{
            drawFit(new Canvas(b),drawable,new RectF(0,0,24,24));
            long r=0,g=0,bl=0,n=0;
            for(int y=0;y<24;y++)for(int x=0;x<24;x++){
                int px=b.getPixel(x,y);if(Color.alpha(px)<180)continue;
                int hi=Math.max(Color.red(px),Math.max(Color.green(px),Color.blue(px)));
                int lo=Math.min(Color.red(px),Math.min(Color.green(px),Color.blue(px)));
                if(hi-lo<20)continue;
                r+=Color.red(px);g+=Color.green(px);bl+=Color.blue(px);n++;
            }
            return n==0?fallback:Color.rgb((int)(r/n),(int)(g/n),(int)(bl/n));
        }catch(RuntimeException e){return fallback;}finally{b.recycle();}
    }
    private static void drawFit(Canvas c,Drawable d,RectF target){
        int w=d.getIntrinsicWidth(),h=d.getIntrinsicHeight();
        if(w<=0||h<=0){w=h=1;}
        float scale=Math.min(target.width()/w,target.height()/h);
        float x=target.centerX()-w*scale/2,y=target.centerY()-h*scale/2;
        Rect old=new Rect(d.getBounds());
        try{d.setBounds(Math.round(x),Math.round(y),Math.round(x+w*scale),Math.round(y+h*scale));d.draw(c);}
        finally{d.setBounds(old);}
    }
    static void drawCrop(Canvas c,Paint p,Bitmap image){
        float scale=Math.max(W/(float)image.getWidth(),H/(float)image.getHeight());
        float w=image.getWidth()*scale,h=image.getHeight()*scale;
        c.drawBitmap(image,null,new RectF((W-w)/2,(H-h)/2,(W+w)/2,(H+h)/2),p);
    }
    private static void fill(Paint p,int color){p.setColor(color);p.setStyle(Paint.Style.FILL);p.setShader(null);}
    private static void stroke(Paint p,int color,float width){
        p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);
    }
    private static void triangle(Canvas c,Paint p,float x,float y,float w,float h){
        Path t=new Path();t.moveTo(x,y);t.lineTo(x,y+h);t.lineTo(x+w,y+h/2);t.close();c.drawPath(t,p);
    }
    private static void brand(Canvas c,Paint p,IconTheme t,String label){
        switch(t.brand){
            case YOUTUBE:
                fill(p,t.ink);c.drawRoundRect(143,79,337,209,36,36,p);
                fill(p,Color.WHITE);triangle(c,p,220,111,57,66);break;
            case BILIBILI:
                stroke(p,t.ink,12);c.drawRoundRect(145,98,335,219,26,26,p);
                c.drawLine(183,68,209,98,p);c.drawLine(296,68,270,98,p);
                c.drawLine(174,146,202,155,p);c.drawLine(278,155,306,146,p);
                Path smile=new Path();smile.moveTo(219,183);smile.quadTo(240,200,261,183);c.drawPath(smile,p);break;
            case PLAYER:
                stroke(p,t.ink,9);c.drawRoundRect(137,77,343,211,25,25,p);
                fill(p,t.ink);triangle(c,p,220,110,58,68);break;
            case CINEMA:
                stroke(p,t.ink,8);c.drawRoundRect(160,70,320,218,17,17,p);
                c.drawLine(187,71,187,217,p);c.drawLine(293,71,293,217,p);
                for(int y:new int[]{105,181}){c.drawLine(160,y,187,y,p);c.drawLine(293,y,320,y,p);}
                fill(p,t.ink);triangle(c,p,222,109,54,70);break;
            case FILES:
                fill(p,t.ink);Path folder=new Path();folder.moveTo(137,101);folder.lineTo(210,101);folder.lineTo(230,120);folder.lineTo(336,120);folder.lineTo(336,210);folder.lineTo(137,210);folder.close();c.drawPath(folder,p);
                c.drawRoundRect(137,125,336,215,12,12,p);break;
            case LIVE:
                stroke(p,t.ink,9);c.drawLine(240,144,211,217,p);c.drawLine(240,144,269,217,p);c.drawLine(223,188,257,188,p);
                c.drawArc(188,91,292,195,-49,98,false,p);c.drawArc(188,91,292,195,131,98,false,p);
                c.drawArc(156,59,324,227,-47,94,false,p);c.drawArc(156,59,324,227,133,94,false,p);
                fill(p,t.ink);c.drawCircle(240,144,10,p);break;
            case MORE:
                fill(p,t.ink);
                for(int y=0;y<2;y++)for(int x=0;x<2;x++)c.drawRoundRect(172+x*75,76+y*75,230+x*75,134+y*75,12,12,p);
                break;
            default: monogram(c,p,t,label);
        }
    }
    private static void monogram(Canvas c,Paint p,IconTheme t,String label){
        fill(p,t.ink);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextSize(108);p.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm=p.getFontMetrics();c.drawText(IconTheme.monogram(label),W/2f,H/2f-(fm.ascent+fm.descent)/2,p);
    }
}
