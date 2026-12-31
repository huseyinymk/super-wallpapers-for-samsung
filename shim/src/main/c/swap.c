/*
 * Super Wallpapers for Samsung - brings Xiaomi's and Meizu's super wallpapers to Samsung Galaxy phones
 * Copyright (C) 2026 Hüseyin Yamakoğlu <huseyin@yamakoglu.com>
 *
 * This file is part of Super Wallpapers for Samsung.
 *
 * Super Wallpapers for Samsung is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Super Wallpapers for Samsung is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Super Wallpapers for Samsung.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

/*
 * Stands between the native engines of Xiaomi's wallpapers and Android's libEGL.so: the converter renames that library
 * in what they need. When an engine hands over a finished picture, `Brightness` changes it first.
 */
#include <EGL/egl.h>
#include <dlfcn.h>
#include <jni.h>
#include <pthread.h>

static JavaVM *vm;
static pthread_key_t attached;
static jclass brightness;
static jmethodID draw;

/* A thread that Java has come to know must say goodbye before it ends. */
static void detach(void *unused) {
    (*vm)->DetachCurrentThread(vm);
}

JNIEXPORT jint JNI_OnLoad(JavaVM *machine, void *reserved) {
    JNIEnv *env;
    if ((*machine)->GetEnv(machine, (void **) &env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass found = (*env)->FindClass(env, "io/github/samsungsuperwallpapers/shim/Brightness");
    if (found == NULL || pthread_key_create(&attached, detach) != 0) return JNI_ERR;
    vm = machine;
    brightness = (*env)->NewGlobalRef(env, found);
    __atomic_store_n(&draw, (*env)->GetStaticMethodID(env, found, "draw", "()V"), __ATOMIC_RELEASE);
    return JNI_VERSION_1_6;
}

static JNIEnv *environment(void) {
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **) &env, JNI_VERSION_1_6) == JNI_OK) return env;
    if ((*vm)->AttachCurrentThreadAsDaemon(vm, &env, NULL) != JNI_OK) return NULL;
    pthread_setspecific(attached, env);
    return env;
}

JNIEXPORT EGLBoolean eglSwapBuffers(EGLDisplay display, EGLSurface surface) {
    static EGLBoolean (*swap)(EGLDisplay, EGLSurface);
    if (swap == NULL) swap = (EGLBoolean (*)(EGLDisplay, EGLSurface)) dlsym(dlopen("libEGL.so", RTLD_NOW), "eglSwapBuffers");
    jmethodID method = __atomic_load_n(&draw, __ATOMIC_ACQUIRE);
    JNIEnv *env = method == NULL ? NULL : environment();
    if (env != NULL) (*env)->CallStaticVoidMethod(env, brightness, method);
    return swap(display, surface);
}
