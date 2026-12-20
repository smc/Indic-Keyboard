LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := koyal_native
LOCAL_SRC_FILES := koyal_native.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/../build/ortNative/headers
LOCAL_CPPFLAGS := -std=c++17 -fexceptions -frtti -O2 -Wall -Wextra
LOCAL_LDFLAGS := -L$(LOCAL_PATH)/../build/ortNative/jni/$(TARGET_ARCH_ABI) -lkoyalort124 -Wl,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := moonshine_input
LOCAL_SRC_FILES := moonshine_input.cpp
LOCAL_CPPFLAGS := -std=c++17 -fexceptions -O2 -Wall
LOCAL_LDFLAGS := -L$(LOCAL_PATH)/../build/ortNative/jni/$(TARGET_ARCH_ABI) -Wl,-z,max-page-size=16384
LOCAL_LDLIBS := -lmoonshine
include $(BUILD_SHARED_LIBRARY)

# Moonshine looks for libonnxruntime.so. Only the compatibility exports live here.
include $(CLEAR_VARS)
LOCAL_MODULE := onnxruntime
LOCAL_SRC_FILES := moonshine_ort.c
LOCAL_C_INCLUDES := $(LOCAL_PATH)/../build/ortNative/headers
LOCAL_LDFLAGS := -L$(LOCAL_PATH)/../build/ortNative/jni/$(TARGET_ARCH_ABI) -Wl,--version-script=$(LOCAL_PATH)/moonshine_ort.map,-z,max-page-size=16384
LOCAL_LDLIBS := -lkoyalort124
include $(BUILD_SHARED_LIBRARY)
