package tv.vela.launcher;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteFullException;
import android.os.Bundle;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Exercises the real SQLite limit using an isolated database and synthetic channel URLs. */
public final class AndroidCatalogCapacityTest extends Instrumentation {
    private TvCatalogCache cache;
    private static final String STREAM=address(7000), LOGO=address(3500);

    private static String address(int length){
        char[] padding=new char[length];
        Arrays.fill(padding,'a');
        return "https://catalog.example.invalid/"+new String(padding);
    }

    private void write(String source,int count,String metadata)throws Exception{
        try(TvCatalogCache.Writer writer=cache.writer(source)){
            for(int i=0;i<count;i++){
                LiveTvData.Channel row=new LiveTvData.Channel("row-"+i,"Channel "+i,"Group",LOGO,
                        Collections.singletonList(STREAM+i));
                writer.add(row,false);
            }
            if(metadata!=null)writer.commit(metadata);
        }
    }

    private void expect(String source,int count,String metadata)throws Exception{
        List<TvCatalogCache.Group> groups=cache.groups(source);
        int actual=groups.isEmpty()?0:groups.get(0).count;
        if(actual!=count||!cache.metadata(source).equals(metadata))
            throw new AssertionError("Wrong cached rows or metadata for "+source+": "+actual);
    }

    private static long occupiedPages(File file){
        try(SQLiteDatabase db=SQLiteDatabase.openDatabase(file.getPath(),null,SQLiteDatabase.OPEN_READONLY);
            Cursor pages=db.rawQuery("PRAGMA page_count",null);Cursor free=db.rawQuery("PRAGMA freelist_count",null)){
            pages.moveToFirst();free.moveToFirst();
            return pages.getLong(0)-free.getLong(0);
        }
    }

    @Override public void onCreate(Bundle args){super.onCreate(args);start();}

    @Override public void onStart(){
        Bundle result=new Bundle();
        Context base=getTargetContext();
        File root=new File(base.getCacheDir(),"catalog-capacity-test");
        File database=new File(root,"tv-catalogs/channels.db");
        Context isolated=new ContextWrapper(base){
            @Override public Context getApplicationContext(){return this;}
            @Override public File getCacheDir(){return root;}
            @Override public SharedPreferences getSharedPreferences(String name,int mode){
                return super.getSharedPreferences("catalog-capacity-test-"+name,mode);
            }
        };
        try{
            if(!TestEmulator.running(this))throw new AssertionError("Owned emulator required");
            SQLiteDatabase.deleteDatabase(database);
            cache=new TvCatalogCache(isolated);
            write("oldest",700,"old");write("second",550,"second");write("refresh",300,"original");
            long before=occupiedPages(database);

            // A genuinely oversized replacement may reclaim other catalogs during the import.
            try{write("refresh",3500,"oversized");throw new AssertionError("Exceeded disk cap");}
            catch(SQLiteFullException expected){}
            expect("oldest",700,"old");expect("second",550,"second");expect("refresh",300,"original");

            if(occupiedPages(database)!=before)throw new AssertionError("Failed import retained pages");

            write("new",900,null);
            expect("oldest",700,"old");expect("second",550,"second");expect("refresh",300,"original");
            expect("new",0,"");
            if(occupiedPages(database)!=before)throw new AssertionError("Cancelled import retained pages");

            for(int i=0;i<2;i++){
                write("new",900,"current");
                expect("oldest",0,"");expect("second",550,"second");expect("refresh",300,"original");
                expect("new",900,"current");
            }

            write("fourth",1,"four");write("fifth",1,"five");
            expect("second",0,"");expect("refresh",300,"original");expect("new",900,"current");
            expect("fourth",1,"four");expect("fifth",1,"five");
            LiveTvData.Channel first=cache.page("new",null,"",null,0).channels.get(0);
            if(!first.streams.equals(Collections.singletonList(STREAM+"0")))throw new AssertionError("Lost encrypted stream");
            try(SQLiteDatabase db=SQLiteDatabase.openDatabase(database.getPath(),null,SQLiteDatabase.OPEN_READONLY);
                Cursor check=db.rawQuery("PRAGMA quick_check",null)){
                if(!check.moveToFirst()||!"ok".equals(check.getString(0)))throw new AssertionError("SQLite integrity");
            }
            if(database.length()>TvCatalogCache.MAX_DISK_BYTES)throw new AssertionError("Database grew past cap");
            result.putString("result","PASS genuine SQLite FULL and cancelled imports keep every prior catalog, fitting import evicts oldest, repeat refresh preserves other sources, four-catalog limit and SQLite integrity.");
        }catch(Throwable failure){result.putString("error",android.util.Log.getStackTraceString(failure));}
        finally{
            SQLiteDatabase.deleteDatabase(database);
            isolated.getSharedPreferences("tv-private",0).edit().clear().commit();
        }
        finish(result.containsKey("error")?1:-1,result);
    }
}
