package tv.vela.launcher;

import android.database.sqlite.SQLiteDatabase;
import java.util.function.Consumer;

/** Apply index and column changes once, including when two launcher processes open an old database. */
final class VelaDatabase {
    private VelaDatabase(){}

    // A read snapshot must remain available while XMLTV is rebuilding the next schedule.
    // Avoid reconfiguring max_page_count on the hot path for each row or logo.
    static SQLiteDatabase guide(java.io.File file,int maxBytes,int version,Consumer<SQLiteDatabase> migrate){
        SQLiteDatabase db=SQLiteDatabase.openDatabase(file.getPath(),null,
            SQLiteDatabase.CREATE_IF_NECESSARY|SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING);
        try{
            if(db.getVersion()<version){
                db.setMaximumSize(maxBytes);
                ensureSchema(db,version,migrate);
            }
            return db;
        }catch(RuntimeException error){db.close();throw error;}
    }

    static void ensureSchema(SQLiteDatabase db,int version,Consumer<SQLiteDatabase> migrate){
        if(db.getVersion()>=version)return;
        db.beginTransaction();
        try{
            if(db.getVersion()<version){
                migrate.accept(db);
                db.setVersion(version);
            }
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
}
