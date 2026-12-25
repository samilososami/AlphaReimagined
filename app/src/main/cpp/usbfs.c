// Acceso mínimo a usbfs. La API de Java no dice por qué falla una lectura ni sabe desbloquear un
// extremo o reiniciar el puerto, y con cámaras de verdad hacen falta las tres cosas.
#include <errno.h>
#include <jni.h>
#include <linux/usbdevice_fs.h>
#include <sys/ioctl.h>

// Trozo que cualquier núcleo de Android puede reservar siempre.
#define CHUNK 16384

static jint result(int n) { return n < 0 ? -errno : n; }

JNIEXPORT jint JNICALL
Java_app_alphareimagined_link_Usbfs_read(JNIEnv *env, jclass c, jint fd, jint ep, jbyteArray into, jint off, jint len, jint timeout) {
    jbyte buf[CHUNK];
    struct usbdevfs_bulktransfer t = {.ep = (unsigned) ep, .len = (unsigned) (len < CHUNK ? len : CHUNK), .timeout = (unsigned) timeout, .data = buf};
    int n = ioctl(fd, USBDEVFS_BULK, &t);
    if (n > 0) (*env)->SetByteArrayRegion(env, into, off, n, buf);
    return result(n);
}

JNIEXPORT jint JNICALL
Java_app_alphareimagined_link_Usbfs_write(JNIEnv *env, jclass c, jint fd, jint ep, jbyteArray from, jint len, jint timeout) {
    jbyte buf[CHUNK];
    if (len > CHUNK) return -EINVAL;
    (*env)->GetByteArrayRegion(env, from, 0, len, buf);
    struct usbdevfs_bulktransfer t = {.ep = (unsigned) ep, .len = (unsigned) len, .timeout = (unsigned) timeout, .data = buf};
    return result(ioctl(fd, USBDEVFS_BULK, &t));
}

JNIEXPORT jint JNICALL
Java_app_alphareimagined_link_Usbfs_clearHalt(JNIEnv *env, jclass c, jint fd, jint ep) {
    unsigned int e = (unsigned) ep;
    return result(ioctl(fd, USBDEVFS_CLEAR_HALT, &e));
}

JNIEXPORT jint JNICALL
Java_app_alphareimagined_link_Usbfs_resetPort(JNIEnv *env, jclass c, jint fd) {
    return result(ioctl(fd, USBDEVFS_RESET, 0));
}

/** Devuelve la interfaz al controlador del sistema para que Android vuelva a montar la tarjeta. */
JNIEXPORT jint JNICALL
Java_app_alphareimagined_link_Usbfs_giveBack(JNIEnv *env, jclass c, jint fd, jint face) {
    unsigned int i = (unsigned) face;
    ioctl(fd, USBDEVFS_RELEASEINTERFACE, &i);
    struct usbdevfs_ioctl command = {.ifno = face, .ioctl_code = USBDEVFS_CONNECT, .data = 0};
    return result(ioctl(fd, USBDEVFS_IOCTL, &command));
}
