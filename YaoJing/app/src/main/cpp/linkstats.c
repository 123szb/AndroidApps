#include <jni.h>
#include <netinet/in.h>
#include <linux/tcp.h>
#include <sys/socket.h>
#include <stddef.h>
#include <EGL/egl.h>
#include <EGL/eglext.h>

JNIEXPORT jint JNICALL
Java_cn_yaojing_app_LinkStats_rttMicros(JNIEnv *env, jclass type, jint fd) {
    struct tcp_info info = {0};
    socklen_t length = sizeof(info);
    if (getsockopt(fd, IPPROTO_TCP, TCP_INFO, &info, &length) ||
        length < offsetof(struct tcp_info, tcpi_rtt) + sizeof(info.tcpi_rtt) ||
        !info.tcpi_rtt) return -1;
    return (jint)info.tcpi_rtt;
}

// These calls run on the EGL producer thread, before swap and after composition.
JNIEXPORT jboolean JNICALL
Java_cn_yaojing_app_Presenter_enableTiming(JNIEnv *env, jclass type) {
    EGLDisplay d=eglGetCurrentDisplay();
    EGLSurface s=eglGetCurrentSurface(EGL_DRAW);
    PFNEGLGETFRAMETIMESTAMPSUPPORTEDANDROIDPROC supported =
        (PFNEGLGETFRAMETIMESTAMPSUPPORTEDANDROIDPROC)eglGetProcAddress("eglGetFrameTimestampSupportedANDROID");
    return supported && eglSurfaceAttrib(d,s,EGL_TIMESTAMPS_ANDROID,EGL_TRUE) &&
        supported(d,s,EGL_DISPLAY_PRESENT_TIME_ANDROID);
}

JNIEXPORT jlong JNICALL
Java_cn_yaojing_app_Presenter_nextId(JNIEnv *env, jclass type) {
    PFNEGLGETNEXTFRAMEIDANDROIDPROC next =
        (PFNEGLGETNEXTFRAMEIDANDROIDPROC)eglGetProcAddress("eglGetNextFrameIdANDROID");
    EGLuint64KHR id=0;
    return next && next(eglGetCurrentDisplay(),eglGetCurrentSurface(EGL_DRAW),&id) ? (jlong)id : -1;
}

JNIEXPORT jlong JNICALL
Java_cn_yaojing_app_Presenter_presentTime(JNIEnv *env, jclass type, jlong id) {
    PFNEGLGETFRAMETIMESTAMPSANDROIDPROC get =
        (PFNEGLGETFRAMETIMESTAMPSANDROIDPROC)eglGetProcAddress("eglGetFrameTimestampsANDROID");
    EGLint name=EGL_DISPLAY_PRESENT_TIME_ANDROID;
    EGLnsecsANDROID time=0;
    return get && get(eglGetCurrentDisplay(),eglGetCurrentSurface(EGL_DRAW),id,1,&name,&time) ? time : -1;
}
