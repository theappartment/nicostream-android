package com.nicostream.demo;
import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
/** App-local encrypted preferences. Backup is disabled in the manifest. */
final class DevicePrivateStore implements PrivateStore {
    private final android.content.SharedPreferences prefs;
    DevicePrivateStore(Context context){prefs=context.getSharedPreferences("nicoflix_private",Context.MODE_PRIVATE);}
    private SecretKey key()throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        String alias="nicoflix.private.v1";
        if(!store.containsAlias(alias)){
            KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());generator.generateKey();
        }
        return (SecretKey)store.getKey(alias,null);
    }
    public synchronized String read(String name)throws Exception {
        String saved=prefs.getString(name,null);if(saved==null)return null;
        String[] parts=saved.split(":",-1);if(parts.length!=2||saved.length()>1048576)throw new Exception("Dati privati non leggibili");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));cipher.updateAAD(name.getBytes("UTF-8"));
        return new String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),"UTF-8");
    }
    public synchronized void write(String name,String value)throws Exception {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());cipher.updateAAD(name.getBytes("UTF-8"));
        String encoded=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(cipher.doFinal(value.getBytes("UTF-8")),Base64.NO_WRAP);
        if(!prefs.edit().putString(name,encoded).commit())throw new Exception("Impossibile salvare i dati privati");
    }
    public synchronized void remove(String name)throws Exception {if(!prefs.edit().remove(name).commit())throw new Exception("Impossibile rimuovere i dati privati");}
}
