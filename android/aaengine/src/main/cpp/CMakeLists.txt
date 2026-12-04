cmake_minimum_required(VERSION 3.22.1)

# Derivado do Open Headunit (AGPL-3.0, commit 388a2a2f293ba55c98af425cad65dbc198062c99), app/src/main/cpp/CMakeLists.txt.
# Mantido SOMENTE o JNI de libusb (usbhelper). Removidos: hur_aaudio (AAudio exige API 26+), hur_xyauto (rádio XYAuto),
# hur_soft_video (FFmpeg por software: fica fora desta fase; o vídeo usa MediaCodec) e hur_time_stretch (opcional).
project("aaengine")

# libusb1.0.so pré-compilada pelo OHU (jniLibs/armeabi-v7a), alinhada a 16 KB
add_library(usb1.0 SHARED IMPORTED)
set_target_properties(usb1.0 PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libusb1.0.so"
)

add_library(usbhelper SHARED usbhelper.c)
target_link_libraries(usbhelper usb1.0 log)
