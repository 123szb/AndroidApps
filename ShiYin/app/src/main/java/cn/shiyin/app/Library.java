package cn.shiyin.app;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import java.io.*;
import java.util.*;

final class Library extends SQLiteOpenHelper {
    private final File dir;
    Library(Context c) {
        super(c,"library.db",null,1);
        dir=c.getFilesDir();
    }
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tracks(id INTEGER PRIMARY KEY, file TEXT UNIQUE, title TEXT, artist TEXT, ms INTEGER, trash INTEGER DEFAULT 0)");
    }
    public void onUpgrade(SQLiteDatabase db,int old,int next) {}
    record Track(long id, File file, String title, String artist, long ms) {}
    void add(File f,String title,String artist,long ms) {
        ContentValues v=new ContentValues();
        v.put("file",f.getName());
        v.put("title",title);
        v.put("artist",artist);
        v.put("ms",ms);
        getWritableDatabase().insertOrThrow("tracks",null,v);
    }
    List<Track> list(boolean trash) {
        List<Track> rows=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,file,title,artist,ms FROM tracks WHERE trash=? ORDER BY id DESC",new String[]{trash?"1":"0"})){
            while(c.moveToNext()) rows.add(new Track(c.getLong(0),new File(dir,c.getString(1)),c.getString(2),c.getString(3),c.getLong(4)));
        }
        return rows;
    }
    void move(Track t,boolean trash) {
        getWritableDatabase().execSQL("UPDATE tracks SET trash=? WHERE id=?",new Object[]{trash?1:0,t.id});
    }
    void rename(Track t,String name) {
        getWritableDatabase().execSQL("UPDATE tracks SET title=? WHERE id=?",new Object[]{name,t.id});
    }
    boolean erase(Track t) {
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try {
            if(db.delete("tracks","id=? AND trash=1",new String[]{""+t.id})!=1) return false;
            if(t.file.exists()&&!t.file.delete()) return false;
            db.setTransactionSuccessful();
            return true;
        } finally {db.endTransaction();}
    }
}
