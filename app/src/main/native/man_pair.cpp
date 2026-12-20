// Client-side ADB pairing. Protocol constants from RikkaApps/Shizuku v13.6.0
// (Apache-2.0, see assets/licenses/shizuku-pairing.txt). No server or exported context handles.
#include <jni.h>
#include <openssl/aead.h>
#include <openssl/curve25519.h>
#include <openssl/evp.h>
#include <openssl/hkdf.h>
#include <openssl/mem.h>

namespace {
constexpr uint8_t client[] = "adb pair client";
constexpr uint8_t server[] = "adb pair server";
constexpr uint8_t purpose[] = "adb pairing_auth aes-128-gcm key";
constexpr size_t info_size = 8192;
constexpr size_t tag_size = 16;

struct PairSecrets {
    uint8_t password[70]{};
    uint8_t shared[SPAKE2_MAX_KEY_SIZE]{};
    uint8_t key[16]{};
    ~PairSecrets() { OPENSSL_cleanse(this, sizeof(*this)); }
};

// One call owns all native state, including on I/O errors and cancellation.
bool exchange(JNIEnv* env, jobject peer, jmethodID call, jint kind,
              const uint8_t* out, int length, uint8_t* in, int expected) {
    jbyteArray payload = env->NewByteArray(length);
    if (!payload) return false;
    env->SetByteArrayRegion(payload, 0, length, reinterpret_cast<const jbyte*>(out));
    if (env->ExceptionCheck()) return false;
    auto reply = static_cast<jbyteArray>(env->CallObjectMethod(peer, call, kind, payload));
    if (env->ExceptionCheck() || !reply || env->GetArrayLength(reply) != expected) return false;
    env->GetByteArrayRegion(reply, 0, expected, reinterpret_cast<jbyte*>(in));
    return !env->ExceptionCheck();
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_aliothmoon_maafw_privileged_direct_PairExchange_pair(
        JNIEnv* env, jobject peer, jbyteArray password, jbyteArray identity) {
    PairSecrets secrets;
    if (env->GetArrayLength(password) != sizeof(secrets.password) ||
        env->GetArrayLength(identity) != info_size) return JNI_FALSE;
    auto call = env->GetMethodID(env->GetObjectClass(peer), "exchange", "(I[B)[B");
    if (!call) return JNI_FALSE;
    env->GetByteArrayRegion(password, 0, sizeof(secrets.password), reinterpret_cast<jbyte*>(secrets.password));
    if (env->ExceptionCheck()) return JNI_FALSE;
    bssl::UniquePtr<SPAKE2_CTX> ctx(SPAKE2_CTX_new(spake2_role_alice, client, sizeof(client), server, sizeof(server)));
    uint8_t pub[SPAKE2_MAX_MSG_SIZE], remote[32];
    size_t size = 0;
    if (!ctx || !SPAKE2_generate_msg(ctx.get(), pub, &size, sizeof(pub), secrets.password, sizeof(secrets.password))
        || !exchange(env, peer, call, 0, pub, size, remote, sizeof(remote))
        || !SPAKE2_process_msg(ctx.get(), secrets.shared, &size, sizeof(secrets.shared), remote, sizeof(remote))
        || !HKDF(secrets.key, sizeof(secrets.key), EVP_sha256(), secrets.shared, size,
                 nullptr, 0, purpose, sizeof(purpose) - 1)) return JNI_FALSE;
    bssl::UniquePtr<EVP_AEAD_CTX> cipher(EVP_AEAD_CTX_new(EVP_aead_aes_128_gcm(), secrets.key,
                                                        sizeof(secrets.key), tag_size));
    uint8_t nonce[12] = {};  // First and only packet in each ADB pairing direction.
    uint8_t plain[info_size], sealed[info_size + tag_size], reply[info_size + tag_size];
    env->GetByteArrayRegion(identity, 0, sizeof(plain), reinterpret_cast<jbyte*>(plain));
    if (env->ExceptionCheck() || !cipher ||
        !EVP_AEAD_CTX_seal(cipher.get(), sealed, &size, sizeof(sealed), nonce, sizeof(nonce),
                           plain, sizeof(plain), nullptr, 0) ||
        !exchange(env, peer, call, 1, sealed, size, reply, sizeof(reply)) ||
        !EVP_AEAD_CTX_open(cipher.get(), plain, &size, sizeof(plain), nonce, sizeof(nonce),
                           reply, sizeof(reply), nullptr, 0)) return JNI_FALSE;
    return size == info_size && plain[1] != 0;
}
