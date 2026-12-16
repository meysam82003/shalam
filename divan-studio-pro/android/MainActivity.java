package ir.divanemtiaz.studiopro;
import android.app.*;
import android.webkit.*;
import android.view.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.util.Base64;
import android.widget.*;
import java.util.*;
import java.io.*;

public final class MainActivity extends Activity {
 static final String HOME="https://studio.invalid/";
 private WebView web;
 private boolean fallback=false;
 private void quick(){
  if(fallback||isFinishing())return;
  fallback=true;startActivity(new Intent(this,QuickStudio.class));finish();
 }
 private ValueCallback<Uri[]> choose;
 private final Bridge bridge=new Bridge();
 private final File cache(){return new File(getCacheDir(),"exports");}
 private void toast(String msg){runOnUiThread(()->Toast.makeText(this,msg,Toast.LENGTH_LONG).show());}
 @Override public void onCreate(Bundle state){
  super.onCreate(state);cache().mkdirs();
  File[] files=cache().listFiles();
  if(files!=null)for(File f:files)if(f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
  FrameLayout root=new FrameLayout(this);root.setBackgroundColor(0xff10141e);
  root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i.consumeSystemWindowInsets();});
  if(getIntent().getBooleanExtra("light",false)){quick();return;}
  try{web=new WebView(this);}catch(RuntimeException e){quick();return;}web.setBackgroundColor(0xff10141e);root.addView(web);setContentView(root);
  Button light=new Button(this);light.setText("ساخت سریع اندروید");
  light.setVisibility(View.GONE);light.setOnClickListener(v->quick());
  root.addView(light,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
  final Runnable offer=()->light.setVisibility(View.VISIBLE);
  root.postDelayed(offer,9000);
  WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setSupportMultipleWindows(false);s.setTextZoom(100);
  s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);web.addJavascriptInterface(bridge,"Divan");
  web.setWebViewClient(new WebViewClient(){
   @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail){
    root.removeView(view);view.destroy();web=null;quick();return true;
   }
   @Override public void onPageFinished(WebView view,String u){root.removeCallbacks(offer);light.setVisibility(View.GONE);}
   @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return !r.getUrl().toString().equals(HOME+"index.html");}
   @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest request){
    Uri u=request.getUrl(); String path=u.getPath();
    if(u.toString().startsWith(HOME)&&path!=null&&path.matches("/(art/)?[a-zA-Z0-9._-]+")&&!path.contains("..")){
     try{
      String ext=path.substring(path.lastIndexOf('.')+1);
      String mime="js".equals(ext)?"application/javascript":"css".equals(ext)?"text/css":"woff2".equals(ext)?"font/woff2":"webmanifest".equals(ext)?"application/manifest+json":MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
      Map<String,String> headers=new HashMap<>();
      headers.put("Content-Security-Policy","default-src 'self'; connect-src 'self' blob: data:; img-src 'self' blob: data:; font-src 'self' blob: data:; media-src 'self' blob:; style-src 'self' 'unsafe-inline'; script-src 'self' 'wasm-unsafe-eval'; worker-src 'self' blob:; frame-src 'none'; base-uri 'none'");
      return new WebResourceResponse(mime==null?"application/octet-stream":mime,"UTF-8",200,"OK",headers,getAssets().open(path.substring(1)));
     }catch(Exception ignored){}
    }
    return new WebResourceResponse("text/plain","utf-8",404,"Not found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
   }
  });
  web.setWebChromeClient(new WebChromeClient(){
   @Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams p){
    if(choose!=null)choose.onReceiveValue(null);choose=cb;
    Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,10);return true;
   }
   @Override public boolean onConsoleMessage(ConsoleMessage m){if(m.messageLevel()==ConsoleMessage.MessageLevel.ERROR)android.util.Log.e("DivanStudio","Web error at "+m.lineNumber()+": "+m.message().substring(0,Math.min(m.message().length(),125)));return true;}
  });
  web.loadUrl(HOME+"index.html");
 }
 @Override public void onBackPressed(){if(web==null){finish();return;}web.evaluateJavascript("window.studioBack&&window.studioBack()",v->{if(!"true".equals(v))moveTaskToBack(true);});}
 @Override protected void onDestroy(){bridge.abortFile();if(web!=null){web.removeJavascriptInterface("Divan");web.destroy();}super.onDestroy();}
 private static boolean content(Uri uri){return uri!=null&&"content".equals(uri.getScheme())&&!"ir.divanemtiaz.studiopro.share".equals(uri.getAuthority());}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==10&&choose!=null){
   ArrayList<Uri> uris=new ArrayList<>();
   if(result==RESULT_OK&&data!=null){ClipData c=data.getClipData();
    if(c!=null){for(int i=0;i<c.getItemCount();i++){Uri u=c.getItemAt(i).getUri();if(content(u))uris.add(u);}}
    else if(content(data.getData()))uris.add(data.getData());}
   choose.onReceiveValue(uris.isEmpty()?null:uris.toArray(new Uri[0]));choose=null;
  }
  if(request==11){
   File src=bridge.file;
   if(result!=RESULT_OK||data==null||!content(data.getData())||src==null){bridge.abortFile();return;}
   Uri dest=data.getData();
   new Thread(()->{
    try(InputStream in=new FileInputStream(src);OutputStream out=getContentResolver().openOutputStream(dest,"w")){
     byte[] b=new byte[65536];int n;while((n=in.read(b))>0)out.write(b,0,n);out.flush();toast("فایل ذخیره شد");
    }catch(Exception e){toast("خطای ذخیره‌سازی");}finally{bridge.abortFile();}
   }).start();
  }
 }
 public final class Bridge {
  File file;OutputStream out;String name,mime;boolean share;
  @JavascriptInterface public synchronized boolean startFile(String filename,String type,boolean sharing){
   if(file!=null||filename.length()>180||filename.contains("/")||type.length()>100)return false;
   try{file=File.createTempFile("divan-",".bin",cache());out=new BufferedOutputStream(new FileOutputStream(file));name=filename;mime=type;share=sharing;return true;}catch(Exception e){abortFile();return false;}
  }
  @JavascriptInterface public synchronized boolean chunk(String data){
   if(out==null||data.length()>300000)return false;
   try{out.write(Base64.decode(data,Base64.DEFAULT));return true;}catch(Exception e){return false;}
  }
  @JavascriptInterface public synchronized boolean endFile(){
   try{out.close();out=null;}catch(Exception e){abortFile();return false;}
   runOnUiThread(()->{
    try{if(share){
     Uri uri=new Uri.Builder().scheme("content").authority("ir.divanemtiaz.studiopro.share").appendPath(file.getName()).appendPath(name).appendQueryParameter("mime",mime).build();
     Intent i=new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
     i.setClipData(ClipData.newRawUri("Divan",uri));startActivity(Intent.createChooser(i,"ارسال فایل"));file=null;
    }else startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,name),11);
    }catch(Exception e){abortFile();toast("ذخیره یا اشتراک ممکن نیست");}
   });return true;
  }
  @JavascriptInterface public synchronized void abortFile(){try{if(out!=null)out.close();}catch(Exception ignored){}out=null;if(file!=null)file.delete();file=null;}
  @JavascriptInterface public void openLight(){runOnUiThread(()->quick());}
  @JavascriptInterface public void copyText(String s){runOnUiThread(()->((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Divan",s)));}
  @JavascriptInterface public void openWeb(String url){
   if(!Arrays.asList("https://chatgpt.com/","https://gemini.google.com/","https://www.canva.com/").contains(url))return;
   runOnUiThread(()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){toast("مرورگر پیدا نشد");}});
  }
 }
}
