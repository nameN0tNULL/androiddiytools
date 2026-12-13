package local.tvlite.player;
import android.content.*;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.util.*;
import org.json.*;

final class ServerStore {
    private final SharedPreferences prefs;
    private static final String ALIAS="tvlite.smb.credentials";
    static final class Profile {
        final String host,login;final boolean guest;
        String lastFolder="",sealed="";
        final ArrayList<String> shares=new ArrayList<>();
        Profile(String h,boolean g,String u){host=h;guest=g;login=u;}
    }
    ServerStore(Context c){prefs=c.getSharedPreferences("servers",0);}
    private JSONObject read(){try{return new JSONObject(prefs.getString("profiles","{}"));}catch(Exception e){return new JSONObject();}}
    private Profile parse(String host,JSONObject o){Profile p=new Profile(host,o.optBoolean("guest",true),o.optString("login"));p.sealed=o.optString("sealed");p.lastFolder=o.optString("folder");JSONArray a=o.optJSONArray("shares");if(a!=null)for(int i=0;i<a.length();i++){String n=a.optString(i);if(!n.isEmpty())p.shares.add(n);}return p;}
    List<Profile> all(){JSONObject o=read();ArrayList<Profile> a=new ArrayList<>();Iterator<String> keys=o.keys();while(keys.hasNext()){String h=keys.next();JSONObject v=o.optJSONObject(h);if(v!=null)a.add(parse(h,v));}a.sort(Comparator.comparing(p->p.host));return a;}
    Profile last(){JSONObject all=read();String h=prefs.getString("last","");JSONObject p=all.optJSONObject(h);if(p!=null)return parse(h,p);List<Profile> list=all();return list.isEmpty()?null:list.get(0);}
    void save(Profile p,String password){try{JSONObject all=read(),o=new JSONObject();o.put("guest",p.guest);o.put("login",p.login);o.put("folder",p.lastFolder);o.put("shares",new JSONArray(p.shares));if(!p.guest&&password!=null){try{o.put("sealed",encrypt(password));}catch(Exception ignored){}}all.put(p.host,o);prefs.edit().putString("profiles",all.toString()).putString("last",p.host).apply();}catch(JSONException ignored){}}
    void saveFolder(String host,String folder){try{JSONObject all=read(),o=all.optJSONObject(host);if(o!=null){o.put("folder",folder);prefs.edit().putString("profiles",all.toString()).putString("last",host).apply();}}catch(JSONException ignored){}}
    void remove(String host){JSONObject all=read();all.remove(host);prefs.edit().putString("profiles",all.toString()).remove("last").apply();}
    private javax.crypto.SecretKey key() throws Exception {KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(!ks.containsAlias(ALIAS)){KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());kg.generateKey();}return (javax.crypto.SecretKey)ks.getKey(ALIAS,null);}
    private String encrypt(String p)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());return Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(p.getBytes(java.nio.charset.StandardCharsets.UTF_8)),Base64.NO_WRAP);}
    String password(Profile p){if(p.guest)return "";if(p.sealed.isEmpty())return null;try{String[] v=p.sealed.split(":",2);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(v[0],Base64.NO_WRAP)));return new String(c.doFinal(Base64.decode(v[1],Base64.NO_WRAP)),java.nio.charset.StandardCharsets.UTF_8);}catch(Exception e){return null;}}
}
