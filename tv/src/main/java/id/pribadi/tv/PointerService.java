package id.pribadi.tv;

import android.accessibilityservice.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.graphics.*;
import android.os.*;
import android.util.DisplayMetrics;

public class PointerService extends AccessibilityService {
    private static volatile PointerService instance;
    private ControlServer controlServer;
    private View pointer;
    private WindowManager windows;
    private WindowManager.LayoutParams layout;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private float x=.5f,y=.5f;
    private float targetX=.5f,targetY=.5f;
    private boolean motionPosted;
    @Override public void onAccessibilityEvent(AccessibilityEvent event){}
    @Override public void onInterrupt(){}
    @Override protected void onServiceConnected() {
        instance=this;
        windows=(WindowManager)getSystemService(WINDOW_SERVICE);
    }
    static boolean connectControl(String certificate) {
        PointerService service=instance;
        if(service==null)return false;
        if(service.controlServer!=null)service.controlServer.close();
        service.controlServer=new ControlServer(service,certificate);
        service.controlServer.start();
        return true;
    }
    boolean replaceFocusedText(String text) {
        // The input-method window can be active while the editable field belongs to the app window.
        for(android.view.accessibility.AccessibilityWindowInfo window:getWindows()) {
            if(window.getType()!=android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION)continue;
            AccessibilityNodeInfo root=window.getRoot();
            if(applyText(root,text))return true;
        }
        return applyText(getRootInActiveWindow(),text);
    }
    private boolean applyText(AccessibilityNodeInfo root,String text) {
        if(root==null)return false;
        AccessibilityNodeInfo focused=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        try {
            if(focused==null || !focused.isEditable())return false;
            Bundle args=new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);
            return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);
        } finally {if(focused!=null)focused.recycle();root.recycle();}
    }
    static boolean available(){return instance!=null;}
    static void move(float x,float y,boolean click) {
        PointerService service=instance;
        if(service==null)return;
        synchronized(service) {
            service.targetX=x;service.targetY=y;
            if(click){service.handler.post(()->service.update(x,y,true));return;}
            if(service.motionPosted)return;
            service.motionPosted=true;
        }
        service.handler.post(()->Choreographer.getInstance().postFrameCallback(time->{
            float nx,ny;
            synchronized(service){nx=service.targetX;ny=service.targetY;service.motionPosted=false;}
            service.update(nx,ny,false);
        }));
    }
    static void swipe(float x1,float y1,float x2,float y2,int duration) {
        PointerService service=instance;
        if(service==null)return;
        service.handler.post(()->{
            DisplayMetrics metrics=new DisplayMetrics();
            service.windows.getDefaultDisplay().getRealMetrics(metrics);
            float sx=Math.max(0,Math.min(1,x1))*(metrics.widthPixels-1);
            float sy=Math.max(0,Math.min(1,y1))*(metrics.heightPixels-1);
            float ex=Math.max(0,Math.min(1,x2))*(metrics.widthPixels-1);
            float ey=Math.max(0,Math.min(1,y2))*(metrics.heightPixels-1);
            Path path=new Path();path.moveTo(sx,sy);path.lineTo(ex,ey);
            service.update(x2,y2,false);
            int action=(Math.abs(ex-sx)>Math.abs(ey-sy) ? ex<sx : ey<sy) ?
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
            if(service.actAt(service.getRootInActiveWindow(),(int)sx,(int)sy,action)) {
                android.util.Log.i("RemotePointer","Scroll action completed");return;
            }
            GestureDescription gesture=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path,0,Math.max(80,Math.min(1200,duration)))).build();
            service.dispatchGesture(gesture,new GestureResultCallback(){
                @Override public void onCompleted(GestureDescription gesture){android.util.Log.i("RemotePointer","Swipe completed");}
                @Override public void onCancelled(GestureDescription gesture){android.util.Log.w("RemotePointer","Swipe cancelled");}
            },service.handler);
        });
    }
    static void hide() {
        PointerService service=instance;
        if(service!=null) service.handler.post(()->{
            if(service.pointer!=null) {
                service.windows.removeView(service.pointer);service.pointer=null;
            }
        });
    }
    private void update(float nx,float ny,boolean click) {
        x=Math.max(0,Math.min(1,nx));y=Math.max(0,Math.min(1,ny));
        DisplayMetrics metrics=new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(metrics);
        int px=(int)(x*(metrics.widthPixels-1)),py=(int)(y*(metrics.heightPixels-1));
        if(pointer==null) {
            pointer=new View(this) {
                private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas canvas) {
                    paint.setColor(Color.BLACK);canvas.drawCircle(16,16,12,paint);
                    paint.setColor(Color.rgb(137,231,192));canvas.drawCircle(16,16,9,paint);
                    paint.setColor(Color.BLACK);canvas.drawCircle(16,16,3,paint);
                }
            };
            layout=new WindowManager.LayoutParams(32,32,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
            layout.gravity=Gravity.TOP|Gravity.LEFT;
            layout.x=px-16;layout.y=py-16;
            windows.addView(pointer,layout);
        } else {
            layout.x=px-16;layout.y=py-16;windows.updateViewLayout(pointer,layout);
        }
        if(click) {
            if(actAt(getRootInActiveWindow(),px,py,AccessibilityNodeInfo.ACTION_CLICK)) {
                android.util.Log.i("RemotePointer","Click action completed");return;
            }
            Path path=new Path();path.moveTo(px,py);
            GestureDescription gesture=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path,0,80)).build();
            boolean accepted=dispatchGesture(gesture,new GestureResultCallback(){
                @Override public void onCompleted(GestureDescription gesture){android.util.Log.i("RemotePointer","Click completed");}
                @Override public void onCancelled(GestureDescription gesture){android.util.Log.w("RemotePointer","Click cancelled");}
            },handler);
            if(!accepted)android.util.Log.w("RemotePointer","Click rejected by TV");
        }
    }
    private boolean actAt(AccessibilityNodeInfo node,int x,int y,int action) {
        if(node==null)return false;
        Rect bounds=new Rect();node.getBoundsInScreen(bounds);
        if(!node.isVisibleToUser() || !bounds.contains(x,y))return false;
        for(int index=node.getChildCount()-1;index>=0;index--) {
            AccessibilityNodeInfo child=node.getChild(index);
            if(child!=null) {
                boolean done=actAt(child,x,y,action);
                child.recycle();
                if(done)return true;
            }
        }
        if(action==AccessibilityNodeInfo.ACTION_CLICK && node.isClickable())
            return node.performAction(action);
        if(action!=AccessibilityNodeInfo.ACTION_CLICK && node.isScrollable())
            return node.performAction(action);
        return false;
    }
    @Override public void onDestroy() {
        if(controlServer!=null)controlServer.close();
        if(pointer!=null) windows.removeView(pointer);
        pointer=null;instance=null;
        super.onDestroy();
    }
}
