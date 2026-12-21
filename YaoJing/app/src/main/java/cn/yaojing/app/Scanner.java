package cn.yaojing.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.Camera;
import android.net.InetAddresses;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

@SuppressWarnings("deprecation")
public final class Scanner extends Activity implements SurfaceHolder.Callback {
    private final ExecutorService decoder=Executors.newSingleThreadExecutor();
    private SurfaceView preview;
    private FrameLayout viewport;
    private TextView hint;
    private Camera camera;
    private boolean ready,resumed,picking,done;
    private int width,height;
    private static final String AIM="对准电脑端「扫码连接」中的二维码";

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(Kit.BG);
        page.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
        });
        hint=new TextView(this);hint.setText(AIM);hint.setTextSize(16);
        hint.setGravity(Gravity.CENTER);hint.setTextColor(Kit.WHITE);
        int bar=Math.round(64*getResources().getDisplayMetrics().density);
        page.addView(hint,-1,bar);
        viewport=new FrameLayout(this);viewport.setBackgroundColor(Color.BLACK);
        page.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
        preview=new SurfaceView(this);preview.getHolder().addCallback(this);
        viewport.addView(preview,-1,-1);
        LinearLayout actions=new LinearLayout(this);page.addView(actions,-1,bar);
        Button back=new Button(this),file=new Button(this);
        back.setText("返回");back.setOnClickListener(v->finish());
        file.setText("从图片识别");file.setOnClickListener(v->{
            picking=true;stopCamera();
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),2);}
            catch(android.content.ActivityNotFoundException e){retry("无法打开图片选择器");}
        });
        actions.addView(back,new LinearLayout.LayoutParams(0,-1,1));
        actions.addView(file,new LinearLayout.LayoutParams(0,-1,1));
        setContentView(page);
        picking=state!=null&&state.getBoolean("picking");
        if(state==null&&!allowed())requestPermissions(new String[]{android.Manifest.permission.CAMERA},1);
    }
    boolean allowed(){return checkSelfPermission(android.Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);startCamera();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putBoolean("picking",picking&&!resumed);
    }
    @Override protected void onResume(){super.onResume();resumed=true;startCamera();}
    @Override protected void onPause(){resumed=false;stopCamera();super.onPause();}
    @Override protected void onDestroy(){decoder.shutdownNow();super.onDestroy();}
    public void surfaceCreated(SurfaceHolder holder){}
    public void surfaceChanged(SurfaceHolder h,int f,int w,int v){ready=true;startCamera();}
    public void surfaceDestroyed(SurfaceHolder holder){ready=false;stopCamera();}
    void stopCamera(){
        if(camera!=null){camera.release();camera=null;}
    }
    void startCamera(){
        if(!ready||!resumed||picking||done||camera!=null||isFinishing())return;
        if(!allowed()){hint.setText("允许使用相机即可扫码，也可以从图片识别");return;}
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();
            int id=0;
            for(;id<Camera.getNumberOfCameras();id++){
                Camera.getCameraInfo(id,info);
                if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK)break;
            }
            camera=Camera.open(id);
            Camera.Parameters p=camera.getParameters();
            Camera.Size size=Collections.min(p.getSupportedPreviewSizes(),
                Comparator.comparingInt(s->Math.abs(s.width*s.height-1280*720)));
            width=size.width;height=size.height;
            p.setPreviewSize(width,height);p.setPreviewFormat(ImageFormat.NV21);
            if(p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            int angle=(info.orientation-getWindowManager().getDefaultDisplay().getRotation()*90+360)%360;
            camera.setDisplayOrientation(angle);
            int w=angle%180==0?width:height,h=angle%180==0?height:width;
            float scale=Math.min(viewport.getWidth()/(float)w,viewport.getHeight()/(float)h);
            preview.setLayoutParams(new FrameLayout.LayoutParams(Math.round(w*scale),Math.round(h*scale),Gravity.CENTER));
            camera.setPreviewDisplay(preview.getHolder());camera.startPreview();
            next(camera);
        }catch(Exception e){stopCamera();hint.setText("后置相机不可用，请从图片识别或返回手动连接");}
    }
    void next(Camera source){
        if(source!=camera||done)return;
        source.setOneShotPreviewCallback((bytes,c)->{
            if(c!=camera||done)return;
            int w=width,h=height;
            decoder.execute(()->{
                String result=null;
                try{result=decode(new PlanarYUVLuminanceSource(bytes,w,h,0,0,w,h,false));}
                catch(ReaderException|RuntimeException ignored){}
                String text=result;
                runOnUiThread(()->{
                    if(camera!=c||done)return;
                    if(text!=null&&accept(text))return;
                    hint.postDelayed(()->next(c),100);
                });
            });
        });
    }
    static String decode(LuminanceSource pixels) throws ReaderException{
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(pixels)),
                Collections.singletonMap(DecodeHintType.TRY_HARDER,Boolean.TRUE)).getText();
    }
    boolean accept(String text){
        String[] parts=text.length()<=400?text.split("\\|",-1):new String[0];
        if(parts.length==3&&parts[0].equals("YJ1")&&parts[1].matches("[A-F0-9]{24}([0-9]{8})?")){
            String[] addresses=parts[2].split(",",-1);
            boolean valid=addresses.length<=8;
            for(String ip:addresses){
                if(!ip.matches("[0-9a-fA-F:]{2,39}")||!InetAddresses.isNumericAddress(ip)){valid=false;break;}
                InetAddress a=InetAddresses.parseNumericAddress(ip);
                if(!(a instanceof Inet6Address)||(a.getAddress()[0]&224)!=32){valid=false;break;}
            }
            if(valid){
                done=true;stopCamera();
                setResult(RESULT_OK,new Intent().putExtra("code",parts[1]).putExtra("addresses",parts[2]));
                finish();return true;
            }
        }
        hint.setText("请扫描遥境电脑端的 IPv6 二维码");return false;
    }
    void retry(String message){picking=false;startCamera();hint.setText(message);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=2)return;
        if(result!=RESULT_OK||data==null||data.getData()==null){retry(AIM);return;}
        hint.setText("正在识别图片…");
        decoder.execute(()->{
            try{
                ImageDecoder.Source source=ImageDecoder.createSource(getContentResolver(),data.getData());
                Bitmap b=ImageDecoder.decodeBitmap(source,(d,info,s)->{
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int longest=Math.max(info.getSize().getWidth(),info.getSize().getHeight());
                    d.setTargetSampleSize(Math.max(1,(longest+2047)/2048));
                });
                int w=b.getWidth(),h=b.getHeight();
                int[] pixels=new int[w*h];b.getPixels(pixels,0,w,0,0,w,h);b.recycle();
                String text=decode(new RGBLuminanceSource(w,h,pixels));
                runOnUiThread(()->{if(!isDestroyed()&&!isFinishing()&&!accept(text))retry("请选择遥境的 IPv6 二维码");});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed())retry("没有识别到二维码，请选择清晰、完整的图片");});}
        });
    }
}
