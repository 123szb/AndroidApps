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
}




