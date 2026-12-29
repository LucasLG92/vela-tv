package tv.vela.launcher;

import android.os.SystemClock;
import android.util.JsonReader;
import android.util.JsonToken;
import java.io.FilterInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Read only the metadata used by the existing Full and Lite release selectors. */
final class VelaReleaseReader {
    private VelaReleaseReader(){}
    interface Guard {void check() throws IOException;}

    static JSONArray read(InputStream source,int byteLimit,int releaseLimit,Guard guard)
            throws IOException,JSONException {
        InputStream limited=new FilterInputStream(source){
            private final long start=SystemClock.elapsedRealtime();
            private int remaining=byteLimit;
            private void account(int count)throws IOException{
                guard.check();
                if(count>remaining||SystemClock.elapsedRealtime()-start>120_000L)
                    throw new IOException("Transfer limit");
                if(count>0)remaining-=count;
            }
            @Override public int read(byte[] b,int offset,int size)throws IOException{
                int count=in.read(b,offset,Math.min(size,remaining+1));
                account(count);
                return count;
            }
            @Override public int read()throws IOException{
                int value=in.read();
                account(value<0?-1:1);
                return value;
            }
        };
        // The caller owns the transport and always closes it, including on partial reads.
        JsonReader json=new JsonReader(new InputStreamReader(limited,StandardCharsets.UTF_8));
        JSONArray releases=new JSONArray();
        json.beginArray();
        for(int i=0;json.hasNext();i++){
            if(i>=releaseLimit||json.peek()!=JsonToken.BEGIN_OBJECT){json.skipValue();continue;}
            JSONObject release=new JSONObject();
            json.beginObject();
            while(json.hasNext()){
                String key=json.nextName();
                if("assets".equals(key)&&json.peek()==JsonToken.BEGIN_ARRAY){
                    release.put(key,assets(json));
                }else if("draft".equals(key)||"prerelease".equals(key)){
                    if(json.peek()!=JsonToken.BOOLEAN)throw new IOException("Invalid release flag");
                    release.put(key,json.nextBoolean());
                }else if("tag_name".equals(key)&&json.peek()==JsonToken.STRING){
                    release.put(key,json.nextString());
                }else json.skipValue();
            }
            json.endObject();
            releases.put(release);
        }
        json.endArray();
        // Reject e.g. a second response appended after a valid-looking empty array.
        if(json.peek()!=JsonToken.END_DOCUMENT)throw new IOException("Unexpected release data");
        guard.check();
        return releases;
    }

    private static JSONArray assets(JsonReader json)throws IOException,JSONException{
        JSONArray assets=new JSONArray();
        json.beginArray();
        for(int i=0;json.hasNext();i++){
            if(i>=32||json.peek()!=JsonToken.BEGIN_OBJECT){json.skipValue();continue;}
            JSONObject item=new JSONObject();
            json.beginObject();
            while(json.hasNext()){
                String key=json.nextName();
                switch(key){
                    case "name":case "state":case "digest":case "browser_download_url":
                        if(json.peek()==JsonToken.STRING)item.put(key,json.nextString());
                        else json.skipValue();
                        break;
                    case "size":
                        if(json.peek()==JsonToken.NUMBER)item.put(key,json.nextLong());
                        else json.skipValue();
                        break;
                    default:json.skipValue();
                }
            }
            json.endObject();
            if(item.optString("name").endsWith(".apk"))assets.put(item);
        }
        json.endArray();
        return assets;
    }
}
