PRODUCT_NAME := k2001n
PRODUCT_DEVICE := k2001n
PRODUCT_BRAND := nwd
PRODUCT_MODEL := K2001N modern
PRODUCT_SHIPPING_API_LEVEL := 29
PRODUCT_COPY_FILES += \
    device/nwd/k2001n/fstab.k2001n:$(TARGET_COPY_OUT_VENDOR)/etc/fstab.k2001n \
    device/nwd/k2001n/init.k2001n.rc:$(TARGET_COPY_OUT_VENDOR)/etc/init/hw/init.k2001n.rc
PRODUCT_PACKAGES += \
    android.hardware.graphics.composer@2.1-service \
    android.hardware.graphics.allocator@3.0-service.minigbm \
    gralloc.minigbm hwcomposer.drm \
    audio.primary.k2001n audio.r_submix.default tinyalsa \
    android.hardware.bluetooth@1.0-service \
    android.hardware.wifi@1.0-service wpa_supplicant \
    android.hardware.light@2.0-service.k2001n \
    android.hardware.health@2.0-service \
    android.hardware.automotive.vehicle@2.0-service.k2001n
# TODO(pesquisa): vehicle HAL stub, sem protocolo MCU (ver hals/README.md)
