// Acceso mínimo a usbfs. La API de Java no dice por qué falla una lectura ni sabe desbloquear un
// extremo o reiniciar el puerto, y con cámaras de verdad hacen falta las tres cosas.
#include <errno.h>
#include <jni.h>
#include <linux/usbdevice_fs.h>
#include <poll.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <time.h>

// Trozo que cualquier núcleo de Android puede reservar siempre.
#define CHUNK 16384

static jint result(int n) { return n < 0 ? -errno : n; }

static long long now_ms(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1000LL + t.tv_nsec / 1000000; }

/** Espera a que termine alguna petición de las encargadas. NULL si se acaba el tiempo o se va la cámara (errno). */
static struct usbdevfs_urb *reap(int fd, int timeout) {
    long long until = now_ms() + timeout;
    for (;;) {
        struct usbdevfs_urb *u = NULL;
        if (ioctl(fd, USBDEVFS_REAPURBNDELAY, &u) == 0) return u;
        if (errno == EINTR) continue;
        if (errno != EAGAIN) return NULL;
        long long left = until - now_ms();
        if (left <= 0) { errno = ETIMEDOUT; return NULL; }
        struct pollfd p = {.fd = fd, .events = POLLOUT};
        if (poll(&p, 1, (int) left) < 0 && errno != EINTR) return NULL;
        // Desenchufada: el aviso llega por aquí y ya no hay nada que recoger.
        if ((p.revents & (POLLERR | POLLHUP)) && ioctl(fd, USBDEVFS_REAPURBNDELAY, &u) != 0) { errno = ENODEV; return NULL; } else if (u) return u;
    }
}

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

/** Qué sabe hacer el núcleo con las peticiones encargadas. */
JNIEXPORT jint JNICALL
Java_app_alphareimagined_link_Usbfs_abilities(JNIEnv *env, jclass c, jint fd) {
    unsigned int caps = 0;
    return ioctl(fd, USBDEVFS_GET_CAPABILITIES, &caps) < 0 ? 0 : (jint) caps;
}

/**
 * Lectura grande de una sola vez. El núcleo la reparte en trozos sueltos de memoria, y la cámara la manda de corrido en
 * lugar de esperar a que se le pida cada 16 KB. Solo con USBDEVFS_CAP_BULK_SCATTER_GATHER.
 */
JNIEXPORT jint JNICALL
Java_app_alphareimagined_link_Usbfs_gulp(JNIEnv *env, jclass c, jint fd, jint ep, jbyteArray into, jint off, jint len, jint timeout) {
    struct usbdevfs_urb u;
    memset(&u, 0, sizeof u);
    void *buf = malloc((size_t) len);
    if (!buf) return -ENOMEM;
    u.type = USBDEVFS_URB_TYPE_BULK; u.endpoint = (unsigned char) ep; u.buffer = buf; u.buffer_length = len;
    jint r;
    if (ioctl(fd, USBDEVFS_SUBMITURB, &u) < 0) r = -errno;
    else {
        struct usbdevfs_urb *done = reap(fd, timeout);
        if (done == &u) r = u.status;
        else {
            r = -errno;
            // Hay que recogerla pase lo que pase: la memoria sigue siendo del núcleo hasta entonces.
            ioctl(fd, USBDEVFS_DISCARDURB, &u);
            struct usbdevfs_urb *late = NULL;
            while (late != &u) if (ioctl(fd, USBDEVFS_REAPURB, &late) < 0 && errno != EINTR) break;
        }
        if (u.actual_length > 0) (*env)->SetByteArrayRegion(env, into, off, u.actual_length, buf);
        if (r == 0) r = u.actual_length;
    }
    free(buf);
    return r;
}

// Vídeo: peticiones isócronas que se turnan para que siempre haya alguna esperando el siguiente paquete.

struct flow { int fd, urbs, packets, size; struct usbdevfs_urb **all; };

static void flow_free(struct flow *f) {
    for (int i = 0; i < f->urbs; i++) if (f->all[i]) ioctl(f->fd, USBDEVFS_DISCARDURB, f->all[i]);
    // Las anuladas también hay que recogerlas antes de soltar su memoria.
    int left = 0;
    for (int i = 0; i < f->urbs; i++) if (f->all[i] && f->all[i]->usercontext) left++;
    while (left > 0) { struct usbdevfs_urb *u = reap(f->fd, 400); if (!u) break; u->usercontext = NULL; left--; }
    for (int i = 0; i < f->urbs; i++) if (f->all[i]) { free(f->all[i]->buffer); free(f->all[i]); }
    free(f->all); free(f);
}

JNIEXPORT jlong JNICALL
Java_app_alphareimagined_link_Usbfs_flowOpen(JNIEnv *env, jclass c, jint fd, jint ep, jint size, jint packets, jint urbs, jboolean bulk) {
    struct flow *f = calloc(1, sizeof *f);
    if (!f) return -ENOMEM;
    f->fd = fd; f->urbs = urbs; f->packets = bulk ? 0 : packets; f->size = size;
    f->all = calloc((size_t) urbs, sizeof *f->all);
    for (int i = 0; f->all && i < urbs; i++) {
        struct usbdevfs_urb *u = calloc(1, sizeof *u + (size_t) f->packets * sizeof(struct usbdevfs_iso_packet_desc));
        if (!u) break;
        f->all[i] = u;
        u->buffer_length = bulk ? size : size * packets;
        u->buffer = malloc((size_t) u->buffer_length);
        u->endpoint = (unsigned char) ep;
        u->type = bulk ? USBDEVFS_URB_TYPE_BULK : USBDEVFS_URB_TYPE_ISO;
        if (!bulk) { u->flags = USBDEVFS_URB_ISO_ASAP; u->number_of_packets = packets; for (int k = 0; k < packets; k++) u->iso_frame_desc[k].length = (unsigned) size; }
        if (!u->buffer || ioctl(fd, USBDEVFS_SUBMITURB, u) < 0) {
            // Con unas cuantas en marcha basta: hay móviles con poca memoria reservada para esto.
            int e = errno; free(u->buffer); free(u); f->all[i] = NULL;
            if (i < 2) { flow_free(f); return -(jlong) (e ? e : ENOMEM); }
            break;
        }
        u->usercontext = u;
    }
    return (jlong) (intptr_t) f;
}

/** Recoge la siguiente petición: los paquetes seguidos en [into] y lo que mide cada uno en [sizes]. Devuelve cuántos. */
JNIEXPORT jint JNICALL
Java_app_alphareimagined_link_Usbfs_flowRead(JNIEnv *env, jclass c, jlong handle, jbyteArray into, jintArray sizes, jint timeout) {
    struct flow *f = (struct flow *) (intptr_t) handle;
    struct usbdevfs_urb *u = reap(f->fd, timeout);
    if (!u) return -errno;
    jint n = 0; jint r = 0;
    if (f->packets == 0) {
        if (u->status < 0 && u->actual_length == 0) r = u->status;
        else { jint len = u->actual_length; (*env)->SetByteArrayRegion(env, into, 0, len, u->buffer); (*env)->SetIntArrayRegion(env, sizes, 0, 1, &len); n = 1; }
    } else {
        jint at = 0; char *p = u->buffer;
        for (int k = 0; k < f->packets; k++, p += f->size) {
            struct usbdevfs_iso_packet_desc *d = &u->iso_frame_desc[k];
            jint len = d->status == 0 ? (jint) d->actual_length : 0;
            if (len > 0) (*env)->SetByteArrayRegion(env, into, at, len, (jbyte *) p);
            (*env)->SetIntArrayRegion(env, sizes, n++, 1, &len);
            at += len;
            d->actual_length = 0; d->status = 0;
        }
    }
    if (ioctl(f->fd, USBDEVFS_SUBMITURB, u) < 0) { u->usercontext = NULL; if (errno == ENODEV) return -ENODEV; }
    return r < 0 ? r : n;
}

JNIEXPORT void JNICALL
Java_app_alphareimagined_link_Usbfs_flowClose(JNIEnv *env, jclass c, jlong handle) { flow_free((struct flow *) (intptr_t) handle); }
