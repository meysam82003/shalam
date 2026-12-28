package android.graphics.pdf;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.*;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;

/** Rasterize the Persian canvas to preserve shaping and right-to-left layout on PDF readers. */
public final class PdfDocument {
    public static final class PageInfo {
        final int w,h;
        private PageInfo(int w,int h){this.w=w;this.h=h;}
        public static final class Builder {
            private final PageInfo info;
            public Builder(int w,int h,int number){info=new PageInfo(w,h);}
            public PageInfo create(){return info;}
        }
    }
    public static final class Page {
        final PageInfo info;
        private final Bitmap image;
        private final Canvas canvas;
        private byte[] jpeg;
        Page(PageInfo info){
            this.info=info;
            image=Bitmap.createBitmap(info.w*2,info.h*2,Bitmap.Config.ARGB_8888);
            canvas=new Canvas(image);
            canvas.drawColor(0xffffffff);
            canvas.scale(2,2);
        }
        public Canvas getCanvas(){return canvas;}
    }
    private final ArrayList<Page> pages=new ArrayList<>();
    public Page startPage(PageInfo info){return new Page(info);}
    public void finishPage(Page p){
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        if(!p.image.compress(Bitmap.CompressFormat.JPEG,94,data))throw new IllegalStateException("JPEG");
        p.jpeg=data.toByteArray();
        p.image.recycle();
        pages.add(p);
    }
    private final ArrayList<Integer> offsets=new ArrayList<>();
    private int size;
    private void emit(OutputStream out,String s)throws IOException{
        byte[] raw=s.getBytes(StandardCharsets.US_ASCII);
        out.write(raw);
        size+=raw.length;
    }
    private void object(OutputStream out,String data)throws IOException{
        offsets.add(size);
        emit(out,offsets.size()+" 0 obj\n"+data);
    }
    public void writeTo(OutputStream out)throws IOException{
        size=0;
        offsets.clear();
        emit(out,"%PDF-1.4\n");
        object(out,"<</Type /Catalog /Pages 2 0 R>>\nendobj\n");
        StringBuilder ids=new StringBuilder();
        for(int i=0;i<pages.size();i++)ids.append(3+i*3).append(" 0 R ");
        object(out,"<</Type /Pages /Count "+pages.size()+" /Kids ["+ids+"]>>\nendobj\n");
        for(Page p:pages){
            int w=p.info.w,h=p.info.h,id=offsets.size()+1;
            object(out,"<</Type /Page /Parent 2 0 R /MediaBox [0 0 "+w+" "+h+"] /Resources <</XObject <</Pic "+
                (id+1)+" 0 R>>>> /Contents "+(id+2)+" 0 R>>\nendobj\n");
            object(out,"<</Type /XObject /Subtype /Image /Width "+2*w+" /Height "+2*h+
                " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length "+p.jpeg.length+">>\nstream\n");
            out.write(p.jpeg);
            size+=p.jpeg.length;
            emit(out,"\nendstream\nendobj\n");
            String draw="q "+w+" 0 0 "+h+" 0 0 cm /Pic Do Q\n";
            object(out,"<</Length "+draw.length()+">>\nstream\n"+draw+"endstream\nendobj\n");
        }
        int start=size,count=offsets.size()+1;
        emit(out,"xref\n0 "+count+"\n0000000000 65535 f \n");
        for(int pos:offsets){
            String num="0000000000"+pos;
            emit(out,num.substring(num.length()-10)+" 00000 n \n");
        }
        emit(out,"trailer\n<</Size "+count+" /Root 1 0 R>>\nstartxref\n"+start+"\n%%EOF\n");
    }
    public void close(){pages.clear();}
}
