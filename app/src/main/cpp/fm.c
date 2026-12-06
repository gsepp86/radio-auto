/*
 * Ponte verso il chip FM della head unit.
 *
 * Il chip e' un combo WCN Unisoc UMW2652 (Wi-Fi/BT/GNSS/FM) montato accanto al
 * SoC Rockchip: l'FM viene esposto dal driver kernel "fm_drv" (cartella
 * unisocfm del pacchetto Unisoc WCN, la stessa famiglia usata dalla MCU/MTK).
 * Il driver crea un device a caratteri (/dev/fm, /dev/fm0, ...) e si comanda
 * con gli ioctl FM_IOC_MAGIC 0xf5: POWERUP, TUNE, SEEK, GETRSSI, MUTE, ...
 *
 * Le strutture e il numero di ioctl dipendono dal kernel: la dimensione
 * codificata nella parola ioctl e' sizeof(struct fm_tune_parm *) e quindi vale
 * 8 bit su kernel a 64 bit e 32 su kernel a 32 bit. Qui si prova prima la
 * dimensione corrente e, se il kernel risponde ENOTTY (ioctl sconosciuto), le
 * altre varianti: cosi' lo stesso APK funziona su entrambi i firmware.
 *
 * Se il nodo non e' il driver FM ma un tuner V4L2 (/dev/radio0) si usa
 * l'interfaccia radio V4L2 standard.
 */

#include <jni.h>
#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
#include <sys/ioctl.h>
#include <linux/videodev2.h>
#include <android/log.h>

#define TAG "RadioAutoFm"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

/* ------------------------------------------------------------------ */
/* ABI "fm_drv" (Unixoc WCN / MTK): magic 0xf5                          */
/* ------------------------------------------------------------------ */

#define FM_IOC_MAGIC 0xf5

#define FM_IOCTL_POWERUP 0
#define FM_IOCTL_POWERDOWN 1
#define FM_IOCTL_TUNE 2
#define FM_IOCTL_SEEK 3
#define FM_IOCTL_MUTE 6
#define FM_IOCTL_GETRSSI 7
#define FM_IOCTL_GETCHIPID 10
#define FM_IOCTL_GETMONOSTERO 13

struct fm_tune_parm {
    uint8_t err;
    uint8_t band;   /* 0 = 87.5-108 MHz, 1 = 76-90, 2 = 76-108 */
    uint8_t space;  /* 0 = 100 kHz, 1 = 200 kHz, 2 = 50 kHz */
    uint8_t hilo;
    uint16_t freq;  /* unita' da 10 kHz: 9710 = 97.10 MHz (IN/OUT) */
};

struct fm_seek_parm {
    uint8_t err;
    uint8_t band;
    uint8_t space;
    uint8_t hilo;
    uint8_t seekdir; /* 0 = verso l'alto, 1 = verso il basso */
    uint8_t seekth;
    uint16_t freq;   /* unita' da 10 kHz (IN/OUT) */
};

static int g_fd = -1;
static int g_mode = 0; /* 1 = fm_drv, 2 = V4L2 */
static int g_size = 8;
static int g_freq10k = 9710;
static int g_chip = -1;
static char g_info[192];

static unsigned long ioctl_word(int nr, int size)
{
    return ((unsigned long) 3u << 30)
           | ((unsigned long) (size & 0x3fff) << 16)
           | ((unsigned long) (FM_IOC_MAGIC & 0xff) << 8)
           | (unsigned long) (nr & 0xff);
}

/* Chiama l'ioctl provando le varianti di dimensione accettate dal kernel. */
static int fm_ioctl(int fd, int nr, void *arg, int argSize)
{
    int sizes[4];
    int n = 0;
    int i;
    int j;
    int r;

    sizes[n++] = g_size;
    if (argSize > 0) {
        sizes[n++] = argSize;
    }
    sizes[n++] = 8;
    sizes[n++] = 4;
    for (i = 0; i < n; i++) {
        int size = sizes[i];
        int dup = 0;
        for (j = 0; j < i; j++) {
            if (sizes[j] == size) {
                dup = 1;
                break;
            }
        }
        if (dup) {
            continue;
        }
        r = ioctl(fd, ioctl_word(nr, size), arg);
        if (r >= 0) {
            g_size = size;
            return r;
        }
        if (errno != ENOTTY) {
            return -errno;
        }
    }
    return -errno;
}

static int chip_powerup(int fd, int freq10k)
{
    struct fm_tune_parm p;
    int r;

    memset(&p, 0, sizeof(p));
    p.band = 0;
    p.space = 0;
    p.hilo = 0;
    p.freq = (uint16_t) freq10k;
    r = fm_ioctl(fd, FM_IOCTL_POWERUP, &p, (int) sizeof(p));
    if (r < 0) {
        return r;
    }
    if (p.err != 0) {
        return -EIO;
    }
    return 0;
}

static int chip_tune(int fd, int freq10k)
{
    struct fm_tune_parm p;
    int r;

    memset(&p, 0, sizeof(p));
    p.band = 0;
    p.space = 0;
    p.freq = (uint16_t) freq10k;
    r = fm_ioctl(fd, FM_IOCTL_TUNE, &p, (int) sizeof(p));
    if (r < 0) {
        return r;
    }
    if (p.err != 0) {
        return -EIO;
    }
    return 0;
}

static int chip_seek(int fd, int freq10k, int up, int th)
{
    struct fm_seek_parm s;
    int r;

    memset(&s, 0, sizeof(s));
    s.band = 0;
    s.space = 0;
    s.seekdir = up ? 0 : 1;
    s.seekth = (uint8_t) (th & 0xff);
    s.freq = (uint16_t) freq10k;
    r = fm_ioctl(fd, FM_IOCTL_SEEK, &s, (int) sizeof(s));
    if (r < 0) {
        return r;
    }
    if (s.err != 0) {
        return -EIO;
    }
    return (int) s.freq;
}

static int chip_id(int fd)
{
    uint16_t id = 0;

    if (fm_ioctl(fd, FM_IOCTL_GETCHIPID, &id, (int) sizeof(id)) < 0) {
        return -1;
    }
    return (int) id;
}

/* ------------------------------------------------------------------ */
/* Fallback V4L2 (/dev/radio0)                                          */
/* ------------------------------------------------------------------ */

static int v4l2_set_freq(int fd, int freq10k)
{
    struct v4l2_frequency f;

    memset(&f, 0, sizeof(f));
    f.tuner = 0;
    f.type = V4L2_TUNER_RADIO;
    /* 1 unita' V4L2 = 62.5 Hz, 1 unita' fm_drv = 10 kHz = 160 unita' V4L2 */
    f.frequency = (uint32_t) freq10k * 160u;
    if (ioctl(fd, VIDIOC_S_FREQUENCY, &f) < 0) {
        return -errno;
    }
    return 0;
}

static int v4l2_init(int fd, int freq10k)
{
    struct v4l2_capability cap;

    memset(&cap, 0, sizeof(cap));
    if (ioctl(fd, VIDIOC_QUERYCAP, &cap) < 0) {
        return -errno;
    }
    if ((cap.capabilities & (V4L2_CAP_RADIO | V4L2_CAP_TUNER)) == 0) {
        return -ENODEV;
    }
    return v4l2_set_freq(fd, freq10k);
}

static int v4l2_seek(int fd, int up)
{
    struct v4l2_hw_freq_seek s;
    struct v4l2_frequency f;

    memset(&s, 0, sizeof(s));
    s.type = V4L2_TUNER_RADIO;
    s.seek_upward = up ? 1 : 0;
    s.wrap_around = 0;
    s.spacing = 0;
    if (ioctl(fd, VIDIOC_S_HW_FREQ_SEEK, &s) < 0) {
        return -errno;
    }
    memset(&f, 0, sizeof(f));
    f.type = V4L2_TUNER_RADIO;
    if (ioctl(fd, VIDIOC_G_FREQUENCY, &f) < 0) {
        return -errno;
    }
    return (int) (f.frequency / 160u);
}

/* ------------------------------------------------------------------ */
/* JNI                                                                  */
/* ------------------------------------------------------------------ */

JNIEXPORT jint JNICALL
Java_it_radiosmart_radioauto_FmNative_open(JNIEnv *env, jclass cls, jstring jpath, jint freq10k)
{
    const char *path;
    int fd;
    int r;
    (void) cls;

    if (g_fd >= 0) {
        return 0;
    }
    if (jpath == NULL) {
        return -EINVAL;
    }
    path = (*env)->GetStringUTFChars(env, jpath, NULL);
    if (path == NULL) {
        return -EINVAL;
    }
    fd = open(path, O_RDWR | O_NONBLOCK);
    if (fd < 0) {
        fd = open(path, O_RDWR);
    }
    if (fd < 0) {
        r = -errno;
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return r;
    }

    g_size = 8;
    r = chip_powerup(fd, (int) freq10k);
    if (r == 0) {
        g_fd = fd;
        g_mode = 1;
        g_freq10k = (int) freq10k;
        g_chip = chip_id(fd);
        snprintf(g_info, sizeof(g_info), "fm_drv su %s, parola ioctl %d bit",
                 path, g_size * 8);
        if (g_chip > 0) {
            char tmp[40];
            snprintf(tmp, sizeof(tmp), ", chip 0x%04x", g_chip);
            strncat(g_info, tmp, sizeof(g_info) - strlen(g_info) - 1);
        }
        LOGI("FM aperto: %s", g_info);
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return 0;
    }
    LOGW("POWERUP fallito su %s: %d", path, r);

    r = v4l2_init(fd, (int) freq10k);
    if (r == 0) {
        g_fd = fd;
        g_mode = 2;
        g_freq10k = (int) freq10k;
        snprintf(g_info, sizeof(g_info), "V4L2 radio su %s", path);
        LOGI("FM aperto: %s", g_info);
        (*env)->ReleaseStringUTFChars(env, jpath, path);
        return 0;
    }
    close(fd);
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return r;
}

JNIEXPORT jint JNICALL
Java_it_radiosmart_radioauto_FmNative_mode(JNIEnv *env, jclass cls)
{
    (void) env;
    (void) cls;
    return g_fd >= 0 ? g_mode : 0;
}

JNIEXPORT jint JNICALL
Java_it_radiosmart_radioauto_FmNative_tune(JNIEnv *env, jclass cls, jint freq10k)
{
    int r;
    (void) env;
    (void) cls;

    if (g_fd < 0) {
        return -ENODEV;
    }
    if (g_mode == 1) {
        r = chip_tune(g_fd, (int) freq10k);
    } else {
        r = v4l2_set_freq(g_fd, (int) freq10k);
    }
    if (r == 0) {
        g_freq10k = (int) freq10k;
    }
    return r;
}

JNIEXPORT jint JNICALL
Java_it_radiosmart_radioauto_FmNative_seek(JNIEnv *env, jclass cls, jint freq10k,
                                           jint up, jint threshold)
{
    int r;
    (void) env;
    (void) cls;

    if (g_fd < 0) {
        return -ENODEV;
    }
    if (g_mode == 1) {
        r = chip_seek(g_fd, (int) freq10k, up != 0, (int) threshold);
    } else {
        r = v4l2_seek(g_fd, up != 0);
    }
    if (r > 0) {
        g_freq10k = r;
    }
    return r;
}

JNIEXPORT jint JNICALL
Java_it_radiosmart_radioauto_FmNative_rssi(JNIEnv *env, jclass cls)
{
    int32_t v = 0;
    int r;
    (void) env;
    (void) cls;

    if (g_fd < 0) {
        return -ENODEV;
    }
    if (g_mode == 1) {
        r = fm_ioctl(g_fd, FM_IOCTL_GETRSSI, &v, (int) sizeof(int32_t));
        if (r < 0) {
            return r;
        }
        return (int) v;
    }
    {
        struct v4l2_tuner t;
        memset(&t, 0, sizeof(t));
        t.index = 0;
        if (ioctl(g_fd, VIDIOC_G_TUNER, &t) < 0) {
            return -errno;
        }
        return (int) (t.signal / 655); /* 0..65535 -> 0..100 */
    }
}

JNIEXPORT jint JNICALL
Java_it_radiosmart_radioauto_FmNative_stereo(JNIEnv *env, jclass cls)
{
    int32_t v = 0;
    int r;
    (void) env;
    (void) cls;

    if (g_fd < 0) {
        return -ENODEV;
    }
    if (g_mode == 1) {
        r = fm_ioctl(g_fd, FM_IOCTL_GETMONOSTERO, &v, (int) sizeof(int32_t));
        if (r < 0) {
            return r;
        }
        return v != 0 ? 1 : 0;
    }
    {
        struct v4l2_tuner t;
        memset(&t, 0, sizeof(t));
        t.index = 0;
        if (ioctl(g_fd, VIDIOC_G_TUNER, &t) < 0) {
            return -errno;
        }
        return (t.rxsubchans & V4L2_TUNER_SUB_STEREO) != 0 ? 1 : 0;
    }
}

JNIEXPORT jint JNICALL
Java_it_radiosmart_radioauto_FmNative_mute(JNIEnv *env, jclass cls, jint on)
{
    uint32_t v = on != 0 ? 1u : 0u;
    (void) env;
    (void) cls;

    if (g_fd < 0) {
        return -ENODEV;
    }
    if (g_mode != 1) {
        return 0;
    }
    return fm_ioctl(g_fd, FM_IOCTL_MUTE, &v, (int) sizeof(uint32_t));
}

JNIEXPORT jstring JNICALL
Java_it_radiosmart_radioauto_FmNative_info(JNIEnv *env, jclass cls)
{
    (void) cls;
    return (*env)->NewStringUTF(env, g_info);
}

JNIEXPORT void JNICALL
Java_it_radiosmart_radioauto_FmNative_closeDevice(JNIEnv *env, jclass cls)
{
    (void) env;
    (void) cls;

    if (g_fd < 0) {
        return;
    }
    if (g_mode == 1) {
        int32_t off = 0;
        fm_ioctl(g_fd, FM_IOCTL_POWERDOWN, &off, (int) sizeof(int32_t));
    }
    close(g_fd);
    g_fd = -1;
    g_mode = 0;
    g_chip = -1;
    g_info[0] = '\0';
}
