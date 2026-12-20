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
