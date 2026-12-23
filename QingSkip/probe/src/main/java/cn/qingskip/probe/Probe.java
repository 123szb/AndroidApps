package cn.qingskip.probe;
import android.app.Activity;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.util.Log;
public class Probe extends Activity {
 long start;
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
 }
 @Override public void onResume(){
  super.onResume();
  FrameLayout f=new FrameLayout(this);
  setContentView(f);
  String shape=getIntent().getStringExtra("visual");
  if(shape!=null){setContentView(new VisualProbe(this,shape));return;}
  String mode=getIntent().getStringExtra("video");
  if(mode!=null){ f.post(()->video(f,mode)); return; }
  Button b=new Button(this);
  String label=getIntent().getStringExtra("label");
  b.setText(label==null?"跳过 5s":label);
  b.setOnClickListener(v->{
   Log.i("SkipProbe","clicked ms="+(SystemClock.uptimeMillis()-start));
   b.setText("已跳过");
  });
  Runnable add=()->{
   start=SystemClock.uptimeMillis();
   Log.i("SkipProbe","added "+b.getText());
   FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,getIntent().getBooleanExtra("center",false)?Gravity.CENTER:Gravity.TOP|Gravity.RIGHT);
   lp.topMargin=(int)(60*getResources().getDisplayMetrics().density);
   if(getIntent().getBooleanExtra("ad",false)){
    TextView marker=new TextView(this);
    String message=getIntent().getStringExtra("message");
    marker.setText(message==null?"广告":message);
    f.addView(marker,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
   }
   f.addView(b,lp);
  };
  int delay=getIntent().getIntExtra("delay",0);
  if(delay>0) f.postDelayed(add,delay); else add.run();
 }
 private TextView item(FrameLayout f,String text,int x,int y,int w,int h){
  TextView v=new TextView(this);
  v.setText(text);
  v.setGravity(Gravity.CENTER);
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(w*f.getWidth()/1216,h*f.getHeight()/2688);
  lp.leftMargin=x*f.getWidth()/1216;
  lp.topMargin=y*f.getHeight()/2688;
  f.addView(v,lp);
  return v;
 }
 private void video(FrameLayout f,String mode){
  item(f,"×",1080,180,100,100).setOnClickListener(v->Log.e("SkipProbe","wrong vote"));
  item(f,"广告",60,930,120,80);
  f.postDelayed(()->{
   start=SystemClock.uptimeMillis();
   Log.i("SkipProbe","video "+mode);
   boolean combined=mode.equals("merged");
   boolean normal=mode.equals("normal");
   TextView prompt=item(f,normal?"3秒后将播放下一集":mode.equals("last")?"1秒后将展示广告":"3秒后将展示广告"+(combined?" 取消":""),
       39,600,combined?481:330,107);
   TextView cancel=combined?prompt:item(f,"取消",370,600,150,107);
   View.OnClickListener done=v->{
    Log.i("SkipProbe","cancel "+mode+" ms="+(SystemClock.uptimeMillis()-start));
    f.removeView(prompt);
    if(!combined) f.removeView(cancel);
   };
   if(combined || mode.equals("drawn")) {
    cancel.setOnTouchListener((v,e)->{
     if(e.getAction()==MotionEvent.ACTION_UP && (!combined || e.getX()>v.getWidth()*.7)) done.onClick(v);
     return true;
    });
    if(!combined) cancel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
   } else cancel.setOnClickListener(done);
   if(!normal && !combined && !mode.equals("last")) for(int i=1;i<=2;i++){
    int seconds=3-i;
    f.postDelayed(()->prompt.setText(seconds+"秒后将展示广告"),1000*i);
   }
   f.postDelayed(()->{
    if(prompt.getParent()!=null) Log.i("SkipProbe","untouched "+mode);
    f.removeView(prompt);
    if(!combined) f.removeView(cancel);
   },mode.equals("last")?1000:3000);
  },getIntent().getIntExtra("delay",5500));
 }
}
