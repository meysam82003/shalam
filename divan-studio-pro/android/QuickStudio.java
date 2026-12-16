package ir.divanemtiaz.studiopro;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.io.*;
import java.util.zip.*;

public final class QuickStudio extends Activity {
 private final Random rng=new Random();
 private JSONObject data;
 private EditText title;
 private Spinner size,game,count;
 private ImageView image;
 private Bitmap preview;
 private TextView status;
 private volatile boolean cancel,busy;
 private Button save;
 private int seed;
 private static final String[] dimensions={"1080 × 1350","1080 × 1080","1080 × 1920","1280 × 720","1080 × 162","1080 × 180"};
 int dp(int d){return Math.round(getResources().getDisplayMetrics().density*d);}
 TextView label(String t,int sp){TextView v=new TextView(this);v.setText(t);v.setTextSize(sp);v.setTextColor(0xffe6e9ff);v.setPadding(0,dp(8),0,dp(8));return v;}
 Spinner choices(String[] s){Spinner b=new Spinner(this);b.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,s));b.setMinimumHeight(dp(48));return b;}
 Button button(String t,boolean main){Button b=new Button(this);b.setText(t);b.setTextSize(15);GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(14));g.setColor(main?0xff94efd4:0xff262641);b.setBackground(g);b.setTextColor(main?0xff0a2421:Color.WHITE);return b;}
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  try{
   InputStream is=getAssets().open("catalog.json");ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=is.read(buf))>0)o.write(buf,0,n);is.close();data=new JSONObject(o.toString("UTF-8"));
   ScrollView root=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);root.addView(l);l.setPadding(dp(18),dp(16),dp(18),dp(22));root.setBackgroundColor(0xff0e1019);l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
   root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
   l.addView(label("استودیو دیوان  /  ساخت سریع",22));
   l.addView(label("موتور سبک اندروید • بدون نیاز به WebView",13));
   image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);l.addView(image,-1,dp(230));
   title=new EditText(this);title.setHint("تیتر دلخواه • اختیاری");title.setSingleLine(true);l.addView(title);
   JSONArray a=data.getJSONArray("topics");String[] names=new String[a.length()+1];names[0]="همهٔ موضوع‌ها";
   for(int i=1;i<names.length;i++)names[i]=a.getJSONObject(i-1).getString("name");
   game=choices(names);l.addView(game);
   size=choices(dimensions);l.addView(size);
   LinearLayout row=new LinearLayout(this);row.addView(label("تعداد طرح‌ها",14),new LinearLayout.LayoutParams(0,-2,1));
   count=choices(new String[]{"1","5","10","20","30","50","100"});count.setSelection(3);row.addView(count,new LinearLayout.LayoutParams(0,-2,1));l.addView(row);
   Button shuffle=button("پیش‌نمایش تازه",false);shuffle.setOnClickListener(v->refresh());l.addView(shuffle);
   status=label("خروجی چندتایی در فایل ZIP ذخیره می‌شود.",13);l.addView(status);
   save=button("ساخت و ذخیره",true);save.setOnClickListener(v->{if(busy){cancel=true;return;}boolean one=count.getSelectedItemPosition()==0;
   startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(one?"image/png":"application/zip").putExtra(Intent.EXTRA_TITLE,"Divan-"+System.currentTimeMillis()+(one?".png":".zip")),42);});l.addView(save);
   Button full=button("باز کردن استودیوی کامل",false);full.setOnClickListener(v->{if(!busy){startActivity(new Intent(this,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));finish();}});l.addView(full);
   setContentView(root);refresh();
  }catch(Exception e){Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show();}
 }
 void refresh(){if(busy)return;seed=rng.nextInt(Integer.MAX_VALUE-1000);try{Bitmap old=preview;preview=draw(seed,size.getSelectedItemPosition(),game.getSelectedItemPosition(),title.getText().toString());image.setImageBitmap(preview);if(old!=null)old.recycle();}catch(Exception e){status.setText("ساخت تصویر ممکن نشد");}}
 @Override protected void onActivityResult(int request,int result,Intent intent){
  super.onActivityResult(request,result,intent);
  if(result!=RESULT_OK||intent==null||request!=42||intent.getData()==null)return;
  String t=title.getText().toString();int n=Integer.parseInt(count.getSelectedItem().toString()),g=game.getSelectedItemPosition(),d=size.getSelectedItemPosition();
  busy=true;cancel=false;save.setText("توقف پس از این طرح");
  new Thread(()->{
   try(OutputStream os=getContentResolver().openOutputStream(intent.getData(),"w")){
    ZipOutputStream z=n>1?new ZipOutputStream(os):null;
    if(z!=null)z.setLevel(0);
    for(int i=0;i<n&&!cancel;i++){
     Bitmap b=draw(seed+i,d,g,t);
     if(z!=null)z.putNextEntry(new ZipEntry("Divan-"+(i+1)+".png"));
     if(!b.compress(Bitmap.CompressFormat.PNG,100,z==null?os:z))throw new IOException();
     b.recycle();if(z!=null)z.closeEntry();
     int done=i+1;runOnUiThread(()->status.setText(done+" / "+n+" آماده"));
    }
    if(z!=null)z.finish();os.flush();runOnUiThread(()->status.append(cancel?" • متوقف شد":" • ذخیره شد"));
   }catch(Exception e){runOnUiThread(()->status.setText("نوشتن فایل ممکن نشد"));}
   finally{busy=false;runOnUiThread(()->save.setText("ساخت و ذخیره"));}
  }).start();
 }
 Bitmap art(String name)throws IOException{try(InputStream s=getAssets().open(name)){return BitmapFactory.decodeStream(s);}}
 void pic(Canvas c,String name,float x,float y,float maxW,float maxH,boolean phone)throws Exception{
  Bitmap b=art(name);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  float z=Math.min(maxW/b.getWidth(),maxH/b.getHeight()),w=b.getWidth()*z,h=b.getHeight()*z;
  RectF r=new RectF(x-w/2,y-h/2,x+w/2,y+h/2);
  if(phone){p.setColor(0xff101320);RectF frame=new RectF(r);frame.inset(-w*.03f,-w*.03f);c.drawRoundRect(frame,w*.09f,w*.09f,p);}
  c.drawBitmap(b,null,r,p);b.recycle();
 }
 void text(Canvas c,String s,float x,float y,float w,float h,int color){
  Paint p=new Paint(1);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);p.setColor(color);p.setTextSize(h);p.setTextSize(h*Math.min(1,w/Math.max(1,p.measureText(s))));c.drawText(s,x,y-(p.descent()+p.ascent())/2,p);
 }
 Bitmap draw(int seed,int dim,int game,String custom)throws Exception{
  Random r=new Random(seed*73811231L);JSONArray a=data.getJSONArray("topics");
  JSONObject g=a.getJSONObject(game==0?seed%a.length():game-1),t=g.getJSONArray("texts").getJSONObject((int)(seed*7L%40));
  JSONArray colors=data.getJSONArray("palettes").getJSONArray(r.nextInt(18));String[] parts=dimensions[dim].split(" × ");
  int W=Integer.parseInt(parts[0]),H=Integer.parseInt(parts[1]);float w=W,h=H;
  Bitmap b=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(1);
  int ink=Color.parseColor(colors.getString(3)),accent=Color.parseColor(colors.getString(5));
  p.setShader(new LinearGradient(0,0,w,h,Color.parseColor(colors.getString(1)),Color.parseColor(colors.getString(2)),Shader.TileMode.CLAMP));c.drawPaint(p);p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setColor(accent);p.setAlpha(42);
  float cx=r.nextFloat()*w,cy=r.nextFloat()*h;
  for(int j=0;j<20;j++){float z=30+j*42;if(seed%3==0)c.drawRoundRect(cx-z,cy-z,cx+z,cy+z,42,42,p);else if(seed%3==1)c.drawCircle(cx,cy,z,p);else c.drawLine(0,j*h/15,w,j*h/15-h*.24f,p);}
  String title=custom.isEmpty()?t.getString("title"):custom,name=g.getString("name"),brand="دیوان امتیاز";
  if(name.contains("مافیا")||name.contains("لیگ"))name+=" • حرفه‌ای";
  if(dim>=4){pic(c,"download.png",85,h/2,126,126,false);pic(c,"art/"+g.getString("logo"),982,h/2,146,h*.84f,false);pic(c,"art/"+g.getString("shot"),831,h/2,78,h*.83f,true);
   text(c,title,470,h*.32f,562,55,ink);text(c,name+"   •   divan-emtiaz.ir",470,h*.73f,558,31,accent);
  }else if(dim==3){boolean flip=seed%2==0;float x=flip?420:860;
   pic(c,"art/"+g.getString("shot"),flip?1030:250,360,337,604,true);pic(c,"art/"+g.getString("logo"),x,131,160,169,false);
   text(c,name,x,260,650,41,accent);text(c,title,x,353,680,80,ink);text(c,t.getString("sub"),x,458,670,40,ink);
   pic(c,"download.png",x-216,586,151,151,false);text(c,"divan-emtiaz.ir",x+71,583,355,43,accent);
  }else{
   boolean flip=seed%2==0;float mid=h*.47f;
   text(c,name+"   •   "+brand,w/2,h*.073f,w*.81f,48,accent);text(c,title,w/2,h*.157f,w*.9f,83,ink);
   pic(c,"art/"+g.getString("shot"),w*(flip?.73f:.27f),mid,w*.4f,h*.43f,true);
   float X=w*(flip?.27f:.73f);
   if(seed%3==0){pic(c,"art/"+data.getJSONArray("avatars").getString(seed%74),X,h*.395f,w*.38f,h*.32f,false);pic(c,"art/"+g.getString("logo"),X,h*.62f,w*.23f,h*.17f,false);}
   else pic(c,"art/"+g.getString("logo"),X,mid,w*.36f,h*.37f,false);
   text(c,t.getString("sub"),w/2,h*.765f,w*.88f,47,ink);
   pic(c,"download.png",w*.21f,h*.89f,205,h*.15f,false);text(c,"divan-emtiaz.ir",w*.625f,h*.89f,w*.5f,61,accent);
  }
  return b;
 }
}
