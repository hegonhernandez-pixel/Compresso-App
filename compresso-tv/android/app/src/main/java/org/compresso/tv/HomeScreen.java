package org.compresso.tv;
import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.webkit.*;
import android.net.Uri;
import androidx.webkit.WebViewAssetLoader;
import java.io.*;
import org.json.*;
public class HomeScreen extends Activity {
 private WebView web; private JSONArray catalog=new JSONArray();
 @Override public void onCreate(Bundle b){super.onCreate(b);
  try(InputStream in=getAssets().open("catalog.json"); ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] buf=new byte[4096]; int n; while((n=in.read(buf))!=-1)out.write(buf,0,n); catalog=new JSONArray(out.toString("UTF-8"));
  }catch(Exception e){android.util.Log.e("CompressoTV","Catalog unavailable",e);}
  web=new WebView(this); setContentView(web);
  WebViewAssetLoader loader=new WebViewAssetLoader.Builder().addPathHandler("/assets/",new WebViewAssetLoader.AssetsPathHandler(this)).build();
  web.setWebViewClient(new WebViewClient(){
   @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){return loader.shouldInterceptRequest(req.getUrl());}
   @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
  });
  WebSettings s=web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setBlockNetworkLoads(true);
  web.addJavascriptInterface(new Bridge(),"CompressoNative"); web.setFocusable(true); web.requestFocus(); web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
 }
 public class Bridge {
  @JavascriptInterface public String catalog(){JSONArray clean=new JSONArray();for(int i=0;i<catalog.length();i++){JSONObject x=catalog.optJSONObject(i);if(x==null)continue;try{JSONObject y=new JSONObject(x.toString());y.remove("url");clean.put(y);}catch(JSONException ignored){}}return clean.toString();}
  @JavascriptInterface public void play(String id){runOnUiThread(()->{for(int i=0;i<catalog.length();i++){JSONObject x=catalog.optJSONObject(i);if(x!=null&&x.optBoolean("enabled")&&x.optString("id").equals(id)&&"https".equals(Uri.parse(x.optString("url")).getScheme())){startActivity(new Intent(HomeScreen.this,VideoPlayer.class).putExtra("url",x.optString("url")));return;}}});}
 }
 @Override protected void onDestroy(){if(web!=null){web.removeJavascriptInterface("CompressoNative");web.destroy();}super.onDestroy();}
}
