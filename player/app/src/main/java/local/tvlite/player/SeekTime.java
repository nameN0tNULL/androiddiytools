package local.tvlite.player;

/** Whole-second selection clamped to a seekable point before the end of a movie. */
final class SeekTime {
    private final long maxSeconds;
    private long seconds;
    SeekTime(long durationMs,long positionMs){
        maxSeconds=Math.max(0,(durationMs-1)/1000);
        seconds=Math.max(0,Math.min(maxSeconds,positionMs/1000));
    }
    long part(int index){switch(index){case 0:return seconds/3600;case 1:return (seconds/60)%60;case 2:return seconds%60;default:throw new IllegalArgumentException("index");}}
    void adjust(int index,int amount){long unit;switch(index){case 0:unit=3600;break;case 1:unit=60;break;case 2:unit=1;break;default:throw new IllegalArgumentException("index");}seconds=Math.max(0,Math.min(maxSeconds,seconds+unit*amount));}
    long millis(){return seconds*1000;}
}
