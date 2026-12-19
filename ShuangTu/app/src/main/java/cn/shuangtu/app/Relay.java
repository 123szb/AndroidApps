package cn.shuangtu.app;
final class Relay {
 static {System.loadLibrary("pilot");}
 static native boolean start(int fd,long wifi,boolean video,long cap);
 static native void path(long network,boolean first);
 static native void stats(long[] out,boolean stop);
}
