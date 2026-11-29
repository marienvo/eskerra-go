#include <jni.h>
#include <string.h>

extern char *parity_initialize(const char *root, const char *index_path);
extern char *parity_query(const char *query);
extern void parity_close(void);
extern void parity_free(char *response);

static jbyteArray to_byte_array(JNIEnv *env, char *response) {
    jsize length = (jsize)strlen(response);
    jbyteArray bytes = (*env)->NewByteArray(env, length);
    if (bytes != NULL) {
        (*env)->SetByteArrayRegion(env, bytes, 0, length, (const jbyte *)response);
    }
    parity_free(response);
    return bytes;
}

JNIEXPORT jbyteArray JNICALL
Java_com_eskerra_go_data_search_SearchParityNative_initialize(
        JNIEnv *env, jobject instance, jbyteArray root, jbyteArray index_path) {
    (void)instance;
    jbyte *root_bytes = (*env)->GetByteArrayElements(env, root, NULL);
    if (root_bytes == NULL) {
        return NULL;
    }
    jbyte *index_bytes = (*env)->GetByteArrayElements(env, index_path, NULL);
    char *response = NULL;
    if (index_bytes != NULL) {
        response = parity_initialize((const char *)root_bytes, (const char *)index_bytes);
        (*env)->ReleaseByteArrayElements(env, index_path, index_bytes, JNI_ABORT);
    }
    (*env)->ReleaseByteArrayElements(env, root, root_bytes, JNI_ABORT);
    return response == NULL ? NULL : to_byte_array(env, response);
}

JNIEXPORT jbyteArray JNICALL
Java_com_eskerra_go_data_search_SearchParityNative_query(
        JNIEnv *env, jobject instance, jbyteArray query) {
    (void)instance;
    jbyte *query_bytes = (*env)->GetByteArrayElements(env, query, NULL);
    if (query_bytes == NULL) {
        return NULL;
    }
    char *response = parity_query((const char *)query_bytes);
    (*env)->ReleaseByteArrayElements(env, query, query_bytes, JNI_ABORT);
    return to_byte_array(env, response);
}

JNIEXPORT void JNICALL
Java_com_eskerra_go_data_search_SearchParityNative_close(JNIEnv *env, jobject instance) {
    (void)env;
    (void)instance;
    parity_close();
}
