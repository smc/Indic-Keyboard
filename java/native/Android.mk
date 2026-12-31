LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
LOCAL_MODULE := koyal_native
LOCAL_SRC_FILES := koyal_native.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/build/ortNative/headers
LOCAL_CPPFLAGS := -std=c++17 -fexceptions -frtti -O2 -Wall -Wextra
LOCAL_LDFLAGS := -L$(LOCAL_PATH)/build/ortNative/jni/$(TARGET_ARCH_ABI) -lkoyalort124 -Wl,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := tinyasr
LOCAL_SRC_FILES := build/tinyasr/$(TARGET_ARCH_ABI)/libtinyasr.a
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := tinyasr_input
LOCAL_SRC_FILES := tinyasr_input.cpp
LOCAL_C_INCLUDES := $(LOCAL_PATH)/build/tinyasr
LOCAL_STATIC_LIBRARIES := tinyasr
LOCAL_LDFLAGS := -Wl,-z,max-page-size=16384 -Wl,--exclude-libs,ALL
LOCAL_LDLIBS := -ldl -llog -lm
include $(BUILD_SHARED_LIBRARY)
