#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

/* ---------- MD5 ---------- */

#define ROTL32(x, c) (((x) << (c)) | ((x) >> (32 - (c))))

static const uint32_t MD5_K[64] = {
        0xd76aa478u, 0xe8c7b756u, 0x242070dbu, 0xc1bdceeeu,
        0xf57c0fafu, 0x4787c62au, 0xa8304613u, 0xfd469501u,
        0x698098d8u, 0x8b44f7afu, 0xffff5bb1u, 0x895cd7beu,
        0x6b901122u, 0xfd987193u, 0xa679438eu, 0x49b40821u,
        0xf61e2562u, 0xc040b340u, 0x265e5a51u, 0xe9b6c7aau,
        0xd62f105du, 0x02441453u, 0xd8a1e681u, 0xe7d3fbc8u,
        0x21e1cde6u, 0xc33707d6u, 0xf4d50d87u, 0x455a14edu,
        0xa9e3e905u, 0xfcefa3f8u, 0x676f02d9u, 0x8d2a4c8au,
        0xfffa3942u, 0x8771f681u, 0x6d9d6122u, 0xfde5380cu,
        0xa4beea44u, 0x4bdecfa9u, 0xf6bb4b60u, 0xbebfbc70u,
        0x289b7ec6u, 0xeaa127fau, 0xd4ef3085u, 0x04881d05u,
        0xd9d4d039u, 0xe6db99e5u, 0x1fa27cf8u, 0xc4ac5665u,
        0xf4292244u, 0x432aff97u, 0xab9423a7u, 0xfc93a039u,
        0x655b59c3u, 0x8f0ccc92u, 0xffeff47du, 0x85845dd1u,
        0x6fa87e4fu, 0xfe2ce6e0u, 0xa3014314u, 0x4e0811a1u,
        0xf7537e82u, 0xbd3af235u, 0x2ad7d2bbu, 0xeb86d391u
};

static const unsigned char MD5_S[64] = {
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21
};

static void md5_block(uint32_t st[4], const unsigned char *p) {
    uint32_t m[16];
    uint32_t a, b, c, d;
    int i;

    for (i = 0; i < 16; i++) {
        m[i] = (uint32_t) p[i * 4]
               | ((uint32_t) p[i * 4 + 1] << 8)
               | ((uint32_t) p[i * 4 + 2] << 16)
               | ((uint32_t) p[i * 4 + 3] << 24);
    }
    a = st[0];
    b = st[1];
    c = st[2];
    d = st[3];

    for (i = 0; i < 64; i++) {
        uint32_t f;
        uint32_t g;
        uint32_t tmp;
        if (i < 16) {
            f = (b & c) | (~b & d);
            g = (uint32_t) i;
        } else if (i < 32) {
            f = (d & b) | (~d & c);
            g = (uint32_t) ((5 * i + 1) & 15);
        } else if (i < 48) {
            f = b ^ c ^ d;
            g = (uint32_t) ((3 * i + 5) & 15);
        } else {
            f = c ^ (b | ~d);
            g = (uint32_t) ((7 * i) & 15);
        }
        tmp = d;
        d = c;
        c = b;
        b = b + ROTL32(a + f + MD5_K[i] + m[g], MD5_S[i]);
        a = tmp;
    }
    st[0] += a;
    st[1] += b;
    st[2] += c;
    st[3] += d;
}

static void md5_hash(const unsigned char *data, size_t len, unsigned char out[16]) {
    uint32_t st[4] = {0x67452301u, 0xefcdab89u, 0x98badcfeu, 0x10325476u};
    unsigned char tail[128];
    size_t i = 0;
    size_t rem;
    size_t total;
    uint64_t bits;
    int k;

    while (len - i >= 64) {
        md5_block(st, data + i);
        i += 64;
    }
    rem = len - i;
    memset(tail, 0, sizeof(tail));
    if (rem > 0) memcpy(tail, data + i, rem);
    tail[rem] = 0x80;
    total = (rem + 1 + 8 <= 64) ? 64 : 128;
    bits = (uint64_t) len * 8u;
    for (k = 0; k < 8; k++) {
        tail[total - 8 + k] = (unsigned char) ((bits >> (8 * k)) & 0xFFu);
    }
    md5_block(st, tail);
    if (total == 128) md5_block(st, tail + 64);

    for (k = 0; k < 4; k++) {
        out[k * 4] = (unsigned char) (st[k] & 0xFFu);
        out[k * 4 + 1] = (unsigned char) ((st[k] >> 8) & 0xFFu);
        out[k * 4 + 2] = (unsigned char) ((st[k] >> 16) & 0xFFu);
        out[k * 4 + 3] = (unsigned char) ((st[k] >> 24) & 0xFFu);
    }
}

JNIEXPORT jstring JNICALL
Java_com_jmreader_app_NativeCodec_nativeMd5(JNIEnv *env, jclass clazz, jbyteArray data) {
    unsigned char *buf;
    unsigned char digest[16];
    char hex[33];
    jsize n;
    int i;

    (void) clazz;
    if (data == NULL) return NULL;
    n = (*env)->GetArrayLength(env, data);
    buf = (unsigned char *) malloc((size_t) (n > 0 ? n : 1));
    if (buf == NULL) return NULL;
    if (n > 0) (*env)->GetByteArrayRegion(env, data, 0, n, (jbyte *) buf);
    md5_hash(buf, (size_t) n, digest);
    free(buf);

    for (i = 0; i < 16; i++) {
        static const char *digits = "0123456789abcdef";
        hex[i * 2] = digits[(digest[i] >> 4) & 0x0F];
        hex[i * 2 + 1] = digits[digest[i] & 0x0F];
    }
    hex[32] = '\0';
    return (*env)->NewStringUTF(env, hex);
}

/* ---------- 图片分块还原 ---------- */

JNIEXPORT void JNICALL
Java_com_jmreader_app_NativeCodec_nativeUnscramble(JNIEnv *env, jclass clazz,
                                                   jintArray pixels, jint width,
                                                   jint height, jint num) {
    jint *px;
    jint *src;
    int i;
    int over;
    int base;
    int w = (int) width;
    int h = (int) height;
    jsize len;

    (void) clazz;
    if (pixels == NULL || w <= 0 || h <= 0 || num <= 1) return;
    len = (*env)->GetArrayLength(env, pixels);
    if ((jlong) w * (jlong) h > (jlong) len) return;

    px = (*env)->GetIntArrayElements(env, pixels, NULL);
    if (px == NULL) return;

    over = h % num;
    base = h / num;
    if (base <= 0) {
        (*env)->ReleaseIntArrayElements(env, pixels, px, JNI_ABORT);
        return;
    }
    src = (jint *) malloc(sizeof(jint) * (size_t) w * (size_t) h);
    if (src == NULL) {
        (*env)->ReleaseIntArrayElements(env, pixels, px, JNI_ABORT);
        return;
    }
    memcpy(src, px, sizeof(jint) * (size_t) w * (size_t) h);

    for (i = 0; i < num; i++) {
        int move = base;
        int y_src = h - (move * (i + 1)) - over;
        int y_dst = move * i;
        if (i == 0) {
            move += over;
        } else {
            y_dst += over;
        }
        if (move <= 0) continue;
        if (y_src < 0 || y_dst < 0 || y_src + move > h || y_dst + move > h) continue;
        memcpy(px + (size_t) y_dst * (size_t) w,
               src + (size_t) y_src * (size_t) w,
               sizeof(jint) * (size_t) move * (size_t) w);
    }
    free(src);
    (*env)->ReleaseIntArrayElements(env, pixels, px, 0);
}
