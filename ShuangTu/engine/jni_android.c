#include <jni.h>
#include <android/multinetwork.h>
#include <poll.h>
#include <stdint.h>
#include <errno.h>
#include "_cgo_export.h"

// Use the Wi-Fi network's own Android resolver, including its private DNS settings.
int ask_android(long long handle,void* input,int n,void* output){
    int fd = android_res_nsend(handle,input,n,0);
    if (fd<0) return -1;
    struct pollfd query={.fd=fd, .events=POLLIN};
    int result;
    do {result=poll(&query,1,4000);} while (result<0 && errno==EINTR);
    if (result<=0){android_res_cancel(fd);return -1;}
    int code=0;
    return android_res_nresult(fd,&code,output,65535);
}


JNIEXPORT jboolean JNICALL Java_cn_shuangtu_app_Relay_start(JNIEnv *e,jclass c,jint fd,jlong wifi,jboolean video,jlong cap){
 return startRelay(fd,wifi,video,cap);
}
JNIEXPORT void JNICALL Java_cn_shuangtu_app_Relay_path(JNIEnv *e,jclass c,jlong h,jboolean first){
 updatePath(h,first);
}
JNIEXPORT void JNICALL Java_cn_shuangtu_app_Relay_stats(JNIEnv *e,jclass c,jlongArray out,jboolean stop){
 if((*e)->GetArrayLength(e,out)!=4)return;
 long long v[4];readRelay(v,stop);
 jlong values[]={v[0],v[1],v[2],v[3]};
 (*e)->SetLongArrayRegion(e,out,0,4,values);
}
