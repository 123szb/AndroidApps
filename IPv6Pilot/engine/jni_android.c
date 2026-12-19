#include <jni.h>
#include <android/multinetwork.h>
#include <poll.h>
#include <stdint.h>
#include <errno.h>
#include "_cgo_export.h"

static JavaVM *vm;
static jclass bridge;
static jmethodID owner;

JNIEXPORT jint JNI_OnLoad(JavaVM *v, void *reserved) {
    JNIEnv *env;
    vm = v;
    if ((*v)->GetEnv(v, (void **)&env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass c = (*env)->FindClass(env, "cn/qingluo/pilot/Relay");
    if (!c) return JNI_ERR;
    bridge = (*env)->NewGlobalRef(env, c);
    owner = (*env)->GetStaticMethodID(env, c, "ownerSlot", "(I[BI[BI)I");
    return owner ? JNI_VERSION_1_6 : JNI_ERR;
}

int owner_slot(int proto,void* source,int sourceport,void* dest,int destport,int length) {
    JNIEnv *env;
    int attach = (*vm)->GetEnv(vm,(void **)&env,JNI_VERSION_1_6) == JNI_EDETACHED;
    if (attach && (*vm)->AttachCurrentThread(vm,&env,NULL) != JNI_OK) return 0;
    jbyteArray first=(*env)->NewByteArray(env,length);
    jbyteArray last=(*env)->NewByteArray(env,length);
    int slot=0;
    if (first && last) {
        (*env)->SetByteArrayRegion(env,first,0,length,source);
        (*env)->SetByteArrayRegion(env,last,0,length,dest);
        slot=(*env)->CallStaticIntMethod(env,bridge,owner,proto,first,sourceport,last,destport);
    }
    if ((*env)->ExceptionCheck(env)) { (*env)->ExceptionClear(env); slot=0; }
    (*env)->DeleteLocalRef(env,first);
    (*env)->DeleteLocalRef(env,last);
    if (attach) (*vm)->DetachCurrentThread(vm);
    return slot;
}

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

JNIEXPORT jboolean JNICALL Java_cn_qingluo_pilot_Relay_start(
    JNIEnv *env,jclass clazz,jint fd,jlong handle,jint slots,jboolean allowUnknown,jboolean prefer,jlong limit){
    return startRelay(fd,handle,slots,allowUnknown,prefer,limit);
}
JNIEXPORT void JNICALL Java_cn_qingluo_pilot_Relay_stats(
    JNIEnv *env,jclass clazz,jlongArray out,jboolean stop,jlong reset){
    jsize length=(*env)->GetArrayLength(env,out);
    if(length<2) return;
    jlong *values=(*env)->GetLongArrayElements(env,out,NULL);
    if(!values) return;
    readRelay((long long*)values,length,stop,reset);
    (*env)->ReleaseLongArrayElements(env,out,values,0);
}
