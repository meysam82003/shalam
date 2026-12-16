package ir.divanemtiaz.studiopro;
import android.content.*;
import android.net.Uri;
import android.database.*;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
public final class SharedFile extends ContentProvider{
 public boolean onCreate(){return true;}
 private File file(Uri u){
  if(u.getPathSegments().size()!=2)throw new SecurityException();
  String n=u.getPathSegments().get(0);
  if(!n.matches("divan-[0-9]+[.]bin"))throw new SecurityException();
  return new File(new File(getContext().getCacheDir(),"exports"),n);
 }
 public String getType(Uri u){return u.getQueryParameter("mime");}
 public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
  if(!"r".equals(mode))throw new SecurityException();
  return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);
 }
 public Cursor query(Uri u,String[] p,String s,String[] a,String o){
  MatrixCursor c=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE});c.addRow(new Object[]{u.getLastPathSegment(),file(u).length()});return c;
 }
 public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
 public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
